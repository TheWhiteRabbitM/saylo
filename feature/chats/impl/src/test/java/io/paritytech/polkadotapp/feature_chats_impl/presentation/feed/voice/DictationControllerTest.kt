package io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.voice

import android.net.Uri
import io.mockk.mockk
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DictationControllerTest {
    private val recording = mockk<Uri>()
    private val transcripts = FakeTranscripts()
    private val controller = DictationController(transcripts)

    @Test
    fun `shows the words of the recording`() = runTest {
        assertNull(controller.state.first())

        controller.write(recording)
        transcripts.finish("ciao a tutti")

        assertEquals(VoiceTranscript.Written("ciao a tutti"), controller.state.first())
    }

    @Test
    fun `asking again after a download keeps the same recording`() = runTest {
        controller.write(recording)
        controller.downloadAndWrite(recording)

        assertEquals(1, transcripts.asked.distinct().size)
    }

    @Test
    fun `the words of a discarded recording never reach the next one`() = runTest {
        controller.write(recording)
        controller.forget()
        assertNull(controller.state.first())
        assertEquals(transcripts.asked, transcripts.forgotten)

        controller.write(recording)
        assertEquals(2, transcripts.asked.distinct().size)
    }

    private class FakeTranscripts : VoiceTranscriptController {
        val asked = mutableListOf<String>()
        val forgotten = mutableListOf<String>()
        private val shown = MutableStateFlow<Map<String, VoiceTranscript>>(emptyMap())

        fun finish(text: String) {
            shown.value += asked.last() to VoiceTranscript.Written(text)
        }

        override fun observe(messageId: String): Flow<VoiceTranscript?> = shown.map { it[messageId] }

        override fun write(messageId: String, recording: Uri) {
            asked += messageId
        }

        override fun downloadAndWrite(messageId: String, recording: Uri) = write(messageId, recording)

        override fun forget(messageId: String) {
            forgotten += messageId
        }
    }
}
