package io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.compose.components.messages

import androidx.compose.foundation.layout.Column
import io.paritytech.polkadotapp.feature_chats_api.presentation.transfer.LocalMultimediaMessageController
import io.paritytech.polkadotapp.feature_chats_api.presentation.transfer.FileTransferUiState
import io.paritytech.polkadotapp.design.components.icon.vectors.Retry
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.paritytech.polkadotapp.design.components.icon.NovaIcons
import io.paritytech.polkadotapp.design.components.icon.vectors.Play
import io.paritytech.polkadotapp.design.components.icon.vectors.VideoPause
import io.paritytech.polkadotapp.design.components.text.NovaText
import io.paritytech.polkadotapp.design.theme.PolkadotTheme
import io.paritytech.polkadotapp.design.theme.SayLoChatColors
import io.paritytech.polkadotapp.feature_chats_api.presentation.model.ChatMessageGrouping
import io.paritytech.polkadotapp.feature_chats_api.presentation.model.ChatMessageSurfaceStyle
import io.paritytech.polkadotapp.feature_chats_api.presentation.model.ChatMessageUiModel
import io.paritytech.polkadotapp.feature_chats_api.presentation.model.MessageAction
import io.paritytech.polkadotapp.feature_chats_api.presentation.model.MessageLayoutInfo
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.compose.components.messages.components.FlatMessageTimestamp
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.voice.LocalVoicePlayer
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.voice.VoiceBars
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.voice.VoicePlayer
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.voice.VoiceWaveform
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.voice.VoiceWaveformReader
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.voice.WAVEFORM_BARS
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.voice.asVoiceTime
import kotlinx.collections.immutable.toImmutableList
import io.paritytech.polkadotapp.common.R as RCommon

private val PLAY_BUTTON_SIZE = 40.dp
private val PLAY_ICON_SIZE = 20.dp
private val BARS_WIDTH = 136.dp
private val BARS_HEIGHT = 28.dp
private const val REST_ALPHA = 0.35f
private val FLAT_BARS = List(WAVEFORM_BARS) { 0f }.toImmutableList()

@Composable
fun VoiceMessage(
    modifier: Modifier = Modifier,
    message: ChatMessageUiModel.Voice,
    showTimestamp: Boolean,
    grouping: ChatMessageGrouping,
    isHighlighted: Boolean,
    canBeReplied: Boolean,
    onMessageAction: (MessageAction) -> Unit,
    onLongPress: (MessageLayoutInfo) -> Unit,
    customBubbleStyle: ChatMessageSurfaceStyle? = null,
) {
    ChatMessageContainer(
        modifier = modifier,
        message = message,
        grouping = grouping,
        isHighlighted = isHighlighted,
        canBeReplied = canBeReplied,
        onMessageAction = onMessageAction,
        onLongPress = onLongPress,
        reactions = message.reactions,
        replyPreview = message.replyPreview,
        surfaceStyle = customBubbleStyle ?: ChatMessageSurfaceStyle.default(message.direction),
    ) {
        Column(modifier = Modifier.padding(PolkadotTheme.spacings.small)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(PolkadotTheme.spacings.small),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VoiceMessageContent(message)

                if (showTimestamp) {
                    FlatMessageTimestamp(modifier = Modifier.align(Alignment.Bottom), message = message)
                }
            }

            VoiceTranscriptSection(message)
        }
    }
}

@Composable
private fun VoiceMessageContent(message: ChatMessageUiModel.Voice) {
    val context = LocalContext.current
    val player = LocalVoicePlayer.current
    val uri = message.uri
    val controller = LocalMultimediaMessageController.current
    val transferState by controller.observe(message.id).collectAsStateWithLifecycle(null)
    val waveform by produceState<VoiceWaveform?>(initialValue = uri?.let(VoiceWaveformReader::cached), uri) {
        if (uri != null) value = VoiceWaveformReader.read(context, uri)
    }
    val isCurrent = player?.currentId == message.id
    val color = message.direction.defaultTextColor

    when (transferState) {
        is FileTransferUiState.Failed,
        is FileTransferUiState.Cancelled -> RoundButton(
            direction = message.direction,
            icon = NovaIcons.Retry,
            description = stringResource(RCommon.string.common_retry),
            isEnabled = true,
            onClick = { controller.redownload(message.id) },
        )

        is FileTransferUiState.InProgress,
        null -> PlayButton(
            direction = message.direction,
            isPlaying = isCurrent && player?.isPlaying == true,
            isEnabled = uri != null,
            onClick = { if (uri != null) player?.toggle(message.id, uri) },
        )
    }

    VoiceBars(
        modifier = Modifier
            .width(BARS_WIDTH)
            .height(BARS_HEIGHT)
            .seekOnTap(player.takeIf { isCurrent }),
        bars = waveform?.bars ?: FLAT_BARS,
        slots = WAVEFORM_BARS,
        progress = { if (isCurrent) player?.progress ?: 0f else 0f },
        color = color,
        restColor = color.copy(alpha = REST_ALPHA),
    )

    waveform?.let {
        val shownTime = if (isCurrent) it.duration * (player?.progress ?: 0f).toDouble() else it.duration
        NovaText(
            text = shownTime.asVoiceTime(),
            style = PolkadotTheme.typography.body.smallEmphasized,
            color = message.direction.subtitleTextColor,
        )
    }
}

private fun Modifier.seekOnTap(player: VoicePlayer?): Modifier =
    if (player == null) {
        this
    } else {
        pointerInput(player) {
            detectTapGestures { position -> player.seekTo((position.x / size.width).coerceIn(0f, 1f)) }
        }
    }

@Composable
private fun PlayButton(
    direction: ChatMessageUiModel.Direction,
    isPlaying: Boolean,
    isEnabled: Boolean,
    onClick: () -> Unit,
) = RoundButton(
    direction = direction,
    icon = if (isPlaying) NovaIcons.VideoPause else NovaIcons.Play,
    description = stringResource(if (isPlaying) RCommon.string.voice_pause else RCommon.string.voice_play),
    isEnabled = isEnabled,
    onClick = onClick,
)

@Composable
private fun RoundButton(
    direction: ChatMessageUiModel.Direction,
    icon: ImageVector,
    description: String,
    isEnabled: Boolean,
    onClick: () -> Unit,
) {
    val iconColor: Color
    val backgroundColor: Color
    when (direction) {
        ChatMessageUiModel.Direction.INCOMING -> {
            iconColor = PolkadotTheme.colors.fg.staticWhite
            backgroundColor = PolkadotTheme.colors.bg.action.primary
        }

        ChatMessageUiModel.Direction.OUTGOING -> {
            iconColor = SayLoChatColors.onOutgoing
            backgroundColor = SayLoChatColors.outgoingStroke
        }
    }

    Box(
        modifier = Modifier
            .size(PLAY_BUTTON_SIZE)
            .clip(PolkadotTheme.shapes.full)
            .background(backgroundColor)
            .clickable(enabled = isEnabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            modifier = Modifier.size(PLAY_ICON_SIZE),
            imageVector = icon,
            contentDescription = description,
            tint = iconColor,
        )
    }
}
