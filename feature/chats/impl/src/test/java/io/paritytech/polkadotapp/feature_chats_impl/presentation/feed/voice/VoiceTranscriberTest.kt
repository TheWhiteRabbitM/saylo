package io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.voice

import android.net.Uri
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.paritytech.polkadotapp.common.utils.InformationSize.Companion.bytes
import io.paritytech.polkadotapp.feature_chats_impl.data.voice.SpeechModel
import io.paritytech.polkadotapp.feature_chats_impl.data.voice.SpeechModelStore
import io.paritytech.polkadotapp.feature_chats_impl.data.voice.SpeechRecognizer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.IOException

class VoiceTranscriberTest {
    private val ready = mutableSetOf<SpeechModel>()
    private val recording = mockk<Uri>()
    private val sound = ShortArray(3)

    private val models = mockk<SpeechModelStore> {
        every { isReady(any()) } answers { firstArg<SpeechModel>() in ready }
        coEvery { download(any(), any()) } answers {
            secondArg<(Long) -> Unit>()(firstArg<SpeechModel>().size)
            ready += firstArg<SpeechModel>()
        }
    }
    private val recognizer = mockk<SpeechRecognizer> {
        coEvery { read(recording) } returns sound
        coEvery { languageOf(sound) } returns "it"
        coEvery { write(sound, any()) } returns "ciao a tutti"
    }
    private val transcriber = VoiceTranscriber(models, recognizer, CoroutineScope(Dispatchers.Unconfined)) { "it" }

    @Test
    fun `nothing is downloaded before the user agrees`() {
        transcriber.write(ID, recording)

        val size = SpeechModel.VOICE_ACTIVITY.size + SpeechModel.LANGUAGE.size + SpeechModel.EN_ES_IT_PT.size
        assertEquals(VoiceTranscript.NeedsDownload(size.bytes), shown())
        coVerify(exactly = 0) { models.download(any(), any()) }
    }

    @Test
    fun `the words come after the download`() {
        transcriber.downloadAndWrite(ID, recording)

        assertEquals(VoiceTranscript.Written("ciao a tutti"), shown())
        assertEquals(setOf(SpeechModel.VOICE_ACTIVITY, SpeechModel.LANGUAGE, SpeechModel.EN_ES_IT_PT), ready)
    }

    @Test
    fun `another language asks again before downloading its file`() {
        coEvery { recognizer.languageOf(sound) } returns "de"

        transcriber.downloadAndWrite(ID, recording)
        assertEquals(VoiceTranscript.NeedsDownload(SpeechModel.FR_DE.size.bytes), shown())

        transcriber.downloadAndWrite(ID, recording)
        assertEquals(VoiceTranscript.Written("ciao a tutti"), shown())
        coVerify { recognizer.write(sound, "de") }
    }

    @Test
    fun `silence has no words`() {
        ready += SpeechModel.entries
        coEvery { recognizer.languageOf(sound) } returns null

        transcriber.write(ID, recording)

        assertEquals(VoiceTranscript.NothingSaid, shown())
    }

    @Test
    fun `a failure can be tried again`() {
        ready += SpeechModel.entries
        coEvery { recognizer.read(recording) } throws IOException()
        transcriber.write(ID, recording)
        assertEquals(VoiceTranscript.Failed, shown())

        coEvery { recognizer.read(recording) } returns sound
        transcriber.write(ID, recording)
        assertEquals(VoiceTranscript.Written("ciao a tutti"), shown())
    }

    @Test
    fun `a forgotten recording leaves no words behind`() {
        ready += SpeechModel.entries
        val listening = CompletableDeferred<ShortArray>()
        coEvery { recognizer.read(recording) } coAnswers { listening.await() }

        transcriber.write(ID, recording)
        transcriber.forget(ID)
        listening.complete(sound)

        assertEquals(null, shown())
    }

    private fun shown(): VoiceTranscript? = runBlocking { transcriber.observe(ID).first() }

    private companion object {
        const val ID = "message"
    }
}
