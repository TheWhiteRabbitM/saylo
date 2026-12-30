package io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.compose.components.messages

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.paritytech.polkadotapp.common.presentation.formatters.space.LocalInformationSizeFormatter
import io.paritytech.polkadotapp.design.components.text.NovaText
import io.paritytech.polkadotapp.design.theme.PolkadotTheme
import io.paritytech.polkadotapp.feature_chats_api.presentation.model.ChatMessageUiModel
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.voice.LocalVoiceTranscriptController
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.voice.VoiceTranscript
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.voice.VoiceTranscriptController
import io.paritytech.polkadotapp.common.R as RCommon

private val MAX_WIDTH = 272.dp

@Composable
internal fun VoiceTranscriptSection(message: ChatMessageUiModel.Voice) {
    val controller = LocalVoiceTranscriptController.current
    val recording = message.uri

    if (controller != null && recording != null) VoiceTranscriptSection(message, recording, controller)
}

@Composable
private fun VoiceTranscriptSection(message: ChatMessageUiModel.Voice, recording: Uri, controller: VoiceTranscriptController) {
    val transcript by remember(controller, message.id) { controller.observe(message.id) }.collectAsStateWithLifecycle(null)

    VoiceTranscriptContent(
        direction = message.direction,
        transcript = transcript,
        onWrite = { controller.write(message.id, recording) },
        onDownload = { controller.downloadAndWrite(message.id, recording) },
    )
}

@Composable
private fun VoiceTranscriptContent(
    direction: ChatMessageUiModel.Direction,
    transcript: VoiceTranscript?,
    onWrite: () -> Unit,
    onDownload: () -> Unit,
) {
    Column(modifier = Modifier.widthIn(max = MAX_WIDTH)) {
        when (transcript) {
            null -> Action(direction, stringResource(RCommon.string.voice_transcribe), onWrite)

            is VoiceTranscript.NeedsDownload -> {
                Note(
                    direction = direction,
                    text = stringResource(
                        RCommon.string.voice_transcribe_download_text,
                        LocalInformationSizeFormatter.current.format(transcript.size)
                    )
                )
                Action(direction, stringResource(RCommon.string.voice_transcribe_download), onDownload)
            }

            is VoiceTranscript.Downloading ->
                Note(direction, stringResource(RCommon.string.chat_message_multimedia_downloading_progress, transcript.percent))

            VoiceTranscript.Writing -> Note(direction, stringResource(RCommon.string.voice_transcribe_writing))

            is VoiceTranscript.Written -> NovaText(
                modifier = Modifier.padding(horizontal = PolkadotTheme.spacings.extraSmall, vertical = PolkadotTheme.spacings.small),
                text = transcript.text,
                style = PolkadotTheme.typography.body.large,
                color = direction.defaultTextColor,
            )

            VoiceTranscript.NothingSaid -> Note(direction, stringResource(RCommon.string.voice_transcribe_nothing))

            VoiceTranscript.Failed -> {
                Note(direction, stringResource(RCommon.string.voice_transcribe_failed))
                Action(direction, stringResource(RCommon.string.common_retry), onWrite)
            }
        }
    }
}

@Composable
private fun Action(direction: ChatMessageUiModel.Direction, text: String, onClick: () -> Unit) {
    NovaText(
        modifier = Modifier
            .clip(PolkadotTheme.shapes.full)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = PolkadotTheme.spacings.small, vertical = PolkadotTheme.spacings.small),
        text = text,
        style = PolkadotTheme.typography.body.smallEmphasized,
        color = direction.defaultTextColor,
    )
}

@Composable
private fun Note(direction: ChatMessageUiModel.Direction, text: String) {
    NovaText(
        modifier = Modifier.padding(horizontal = PolkadotTheme.spacings.small, vertical = PolkadotTheme.spacings.extraSmall),
        text = text,
        style = PolkadotTheme.typography.body.small,
        color = direction.subtitleTextColor,
    )
}

@Preview(showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun VoiceTranscriptPreview() {
    PolkadotTheme {
        VoiceTranscriptContent(
            direction = ChatMessageUiModel.Direction.INCOMING,
            transcript = VoiceTranscript.Written("Ci vediamo alle otto davanti alla stazione."),
            onWrite = {},
            onDownload = {},
        )
    }
}
