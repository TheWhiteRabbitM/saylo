package io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.voice

import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import io.paritytech.polkadotapp.common.utils.InformationSize
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageId
import kotlinx.coroutines.flow.Flow

@Immutable
sealed interface VoiceTranscript {
    /** The recognizer needs files that are not on the phone yet. */
    data class NeedsDownload(val size: InformationSize) : VoiceTranscript
    data class Downloading(val percent: Int) : VoiceTranscript
    data object Writing : VoiceTranscript
    data class Written(val text: String) : VoiceTranscript
    data object NothingSaid : VoiceTranscript
    data object Failed : VoiceTranscript
}

interface VoiceTranscriptController {
    /** Null until somebody asks for the words of the message. */
    fun observe(messageId: ChatMessageId): Flow<VoiceTranscript?>

    fun write(messageId: ChatMessageId, recording: Uri)

    fun downloadAndWrite(messageId: ChatMessageId, recording: Uri)

    /** Drops the words, also those still being written. */
    fun forget(messageId: ChatMessageId)
}

internal val LocalVoiceTranscriptController = staticCompositionLocalOf<VoiceTranscriptController?> { null }
