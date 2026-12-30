package io.paritytech.polkadotapp.feature_chats_impl.data.voice

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import io.paritytech.polkadotapp.tinyasr.TinyAsrNative
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import kotlin.time.Duration.Companion.minutes

/** Writes out a recording on this phone. The sound is never sent anywhere. */
internal class SpeechRecognizer @Inject constructor(
    @ApplicationContext private val context: Context,
    private val models: SpeechModelStore,
) {
    suspend fun read(recording: Uri): ShortArray = withContext(Dispatchers.IO) {
        val samples = SpeechSamples()
        val duration = AudioDecoder.decode(context, recording, LONGEST_WRITTEN, samples::add)
        if (duration > LONGEST_WRITTEN) throw IllegalArgumentException("The recording is too long")
        samples.toArray()
    }

    /** Null when nobody speaks. */
    suspend fun languageOf(sound: ShortArray): String? = withContext(Dispatchers.Default) {
        TinyAsrNative.detect(
            lidPath = models.path(SpeechModel.LANGUAGE),
            vadPath = models.path(SpeechModel.VOICE_ACTIVITY),
            candidates = SpeechModel.LANGUAGES.joinToString(","),
            pcm = sound,
        ).ifEmpty { null }
    }

    suspend fun write(sound: ShortArray, language: String): String = withContext(Dispatchers.Default) {
        TinyAsrNative.transcribe(
            asrPath = models.path(SpeechModel.of(language)),
            vadPath = models.path(SpeechModel.VOICE_ACTIVITY),
            lang = language,
            pcm = sound,
        ).trim()
    }

    private companion object {
        val LONGEST_WRITTEN = 15.minutes
    }
}
