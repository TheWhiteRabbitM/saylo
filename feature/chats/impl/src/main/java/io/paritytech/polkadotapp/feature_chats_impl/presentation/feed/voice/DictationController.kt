package io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.voice

import android.net.Uri
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import java.util.UUID
import javax.inject.Inject

/** Writes out the recording that is still in the message bar, so its words can be sent instead of the sound. */
class DictationController @Inject constructor(
    private val transcripts: VoiceTranscriptController,
) {
    // A new name for each recording, so the words of a discarded one never end up in the next.
    private val dictation = MutableStateFlow<String?>(null)

    /** Null until somebody asks for the words of the recording. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val state: Flow<VoiceTranscript?> = dictation.flatMapLatest { id -> if (id == null) flowOf(null) else transcripts.observe(id) }

    fun write(recording: Uri) = transcripts.write(currentId(), recording)

    fun downloadAndWrite(recording: Uri) = transcripts.downloadAndWrite(currentId(), recording)

    fun forget() {
        dictation.value?.let(transcripts::forget)
        dictation.value = null
    }

    private fun currentId(): String = dictation.value ?: UUID.randomUUID().toString().also { dictation.value = it }
}
