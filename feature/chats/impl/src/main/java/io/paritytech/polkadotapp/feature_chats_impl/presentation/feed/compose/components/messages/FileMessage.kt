package io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.compose.components.messages

import io.paritytech.polkadotapp.feature_chats_api.presentation.transfer.LocalMultimediaMessageController
import io.paritytech.polkadotapp.feature_chats_api.presentation.transfer.FileTransferUiState
import io.paritytech.polkadotapp.feature_chats_api.presentation.transfer.FileTransferDirection
import io.paritytech.polkadotapp.feature_chats_api.presentation.model.MessageLayoutInfo
import io.paritytech.polkadotapp.feature_chats_api.presentation.model.MessageAction
import io.paritytech.polkadotapp.design.components.icon.vectors.Downloading
import io.paritytech.polkadotapp.design.components.icon.vectors.Retry
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.runtime.getValue
import io.paritytech.polkadotapp.design.theme.SayLoChatColors
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import io.paritytech.polkadotapp.common.presentation.formatters.space.InformationSizeFormatter
import io.paritytech.polkadotapp.common.presentation.formatters.space.LocalInformationSizeFormatter
import io.paritytech.polkadotapp.common.utils.InformationSize.Companion.bytes
import io.paritytech.polkadotapp.common.utils.openFile
import io.paritytech.polkadotapp.design.components.icon.NovaIcon
import io.paritytech.polkadotapp.design.components.icon.NovaIcons
import io.paritytech.polkadotapp.design.components.icon.vectors.FileOutlined
import io.paritytech.polkadotapp.design.components.surface.PolkadotSurface
import io.paritytech.polkadotapp.design.components.text.NovaText
import io.paritytech.polkadotapp.design.theme.PolkadotTheme
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageOrigin
import io.paritytech.polkadotapp.feature_chats_api.presentation.model.ChatMessageGrouping
import io.paritytech.polkadotapp.feature_chats_api.presentation.model.ChatMessageSurfaceStyle
import io.paritytech.polkadotapp.feature_chats_api.presentation.model.ChatMessageUiModel
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.compose.components.messages.components.FlatMessageTimestamp
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.compose.components.messages.components.TextMessageLayout
import io.paritytech.polkadotapp.feature_chats_impl.presentation.formatter.ChatMessageTimeFormatter
import io.paritytech.polkadotapp.feature_chats_impl.presentation.formatter.LocalChatMessageTimeFormatter
import java.util.UUID
import io.paritytech.polkadotapp.common.R as RCommon

@Composable
fun FileMessage(
    modifier: Modifier = Modifier,
    message: ChatMessageUiModel.File,
    showTimestamp: Boolean,
    grouping: ChatMessageGrouping,
    isHighlighted: Boolean,
    canBeReplied: Boolean = false,
    onMessageAction: (MessageAction) -> Unit = {},
    onLongPress: (MessageLayoutInfo) -> Unit = {},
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
        val hasInlineTimestamp = message.text == null && showTimestamp
        val hasTextBelow = message.text != null

        Row {
            Column(
                modifier = Modifier.weight(1f)
            ) {
                FileMessageContent(
                    modifier = Modifier.padding(
                        start = PolkadotTheme.spacings.extraMedium,
                        end = if (hasInlineTimestamp) PolkadotTheme.spacings.zero else PolkadotTheme.spacings.extraMedium,
                        top = PolkadotTheme.spacings.small,
                        bottom = if (hasTextBelow) PolkadotTheme.spacings.zero else PolkadotTheme.spacings.small
                    ),
                    message = message
                )

                if (hasTextBelow) {
                    val timestampComposable = if (showTimestamp) {
                        @Composable {
                            FlatMessageTimestamp(message = message)
                        }
                    } else {
                        null
                    }

                    TextMessageLayout(
                        modifier = Modifier.fillMaxWidth(),
                        text = message.text.orEmpty(),
                        style = PolkadotTheme.typography.body.large,
                        color = message.direction.defaultTextColor,
                        timestamp = timestampComposable,
                        direction = message.direction
                    )
                }
            }

            if (hasInlineTimestamp) {
                FlatMessageTimestamp(
                    modifier = Modifier
                        .align(Alignment.Bottom)
                        .padding(
                            horizontal = PolkadotTheme.spacings.small,
                            vertical = PolkadotTheme.spacings.tiny
                        ),
                    message = message
                )
            }
        }
    }
}

@Composable
private fun FileMessageContent(
    modifier: Modifier = Modifier,
    message: ChatMessageUiModel.File
) {
    val sizeFormatter = LocalInformationSizeFormatter.current
    val controller = LocalMultimediaMessageController.current
    val transferState by controller.observe(message.id).collectAsStateWithLifecycle(null)
    val canRetry = transferState is FileTransferUiState.Failed || transferState is FileTransferUiState.Cancelled

    val context = LocalContext.current
    val uri = message.uri

    Row(
        modifier = Modifier
            .clickable(
                enabled = canRetry || uri != null,
                onClick = {
                    if (canRetry) {
                        controller.redownload(message.id)
                    } else if (uri != null) {
                        context.openFile(uri)
                    }
                }
            )
            .then(modifier),
        horizontalArrangement = Arrangement.spacedBy(PolkadotTheme.spacings.extraMedium),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FileIcon(
            direction = message.direction,
            icon = when {
                canRetry -> NovaIcons.Retry
                uri == null -> NovaIcons.Downloading
                else -> NovaIcons.FileOutlined
            }
        )

        Column(
            modifier = Modifier.weight(1f)
        ) {
            NovaText(
                text = message.fileName.ifBlank { stringResource(RCommon.string.chat_attachment_name_file) },
                style = PolkadotTheme.typography.paragraph.large,
                color = message.direction.defaultTextColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            NovaText(
                text = transferState.label() ?: sizeFormatter.format(message.size),
                style = PolkadotTheme.typography.body.smallEmphasized,
                color = message.direction.subtitleTextColor
            )
        }
    }
}

@Composable
private fun FileTransferUiState?.label(): String? = when (this) {
    is FileTransferUiState.InProgress -> stringResource(
        when (direction) {
            FileTransferDirection.UPLOAD -> RCommon.string.chat_message_multimedia_uploading_progress
            FileTransferDirection.DOWNLOAD -> RCommon.string.chat_message_multimedia_downloading_progress
        },
        progress.inPercents.toInt()
    )

    is FileTransferUiState.Failed -> stringResource(
        when (direction) {
            FileTransferDirection.UPLOAD -> RCommon.string.chat_message_multimedia_uploading_failed
            FileTransferDirection.DOWNLOAD -> RCommon.string.chat_message_multimedia_downloading_failed
        }
    )

    is FileTransferUiState.Cancelled,
    null -> null
}

@Composable
private fun FileIcon(direction: ChatMessageUiModel.Direction, icon: ImageVector) {
    val iconColor: Color
    val backgroundColor: Color

    when (direction) {
        ChatMessageUiModel.Direction.INCOMING -> {
            iconColor = PolkadotTheme.colors.fg.primary
            backgroundColor = PolkadotTheme.colors.bg.surface.nested
        }

        ChatMessageUiModel.Direction.OUTGOING -> {
            iconColor = SayLoChatColors.onOutgoing
            backgroundColor = SayLoChatColors.outgoingNested
        }
    }

    PolkadotSurface(
        shape = PolkadotTheme.shapes.full,
        color = backgroundColor,
        contentAlignment = Alignment.Center
    ) {
        NovaIcon(
            modifier = Modifier
                .padding(PolkadotTheme.spacings.smallIncreased)
                .size(20.dp),
            imageVector = icon,
            tint = iconColor
        )
    }
}

@Preview
@Composable
private fun FileMessagePreview() {
    PolkadotTheme {
        CompositionLocalProvider(
            LocalChatMessageTimeFormatter provides ChatMessageTimeFormatter.mocked(),
            LocalInformationSizeFormatter provides InformationSizeFormatter.mocked(),
            LocalChatFeedTimestampAnchor provides System.currentTimeMillis()
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(PolkadotTheme.spacings.mediumIncreased)
            ) {
                FileMessage(
                    modifier = Modifier.fillMaxWidth(),
                    message = ChatMessageUiModel.File(
                        id = UUID.randomUUID().toString(),
                        timestamp = 0L,
                        direction = ChatMessageUiModel.Direction.INCOMING,
                        status = ChatMessageUiModel.Status.SENT,
                        fileName = "Stencil.PDF",
                        size = 390_000L.bytes,
                        thumbnailUri = null,
                        text = "What’s keeping you busy?",
                        origin = ChatMessageOrigin.User,
                        uri = "".toUri()
                    ),
                    showTimestamp = true,
                    grouping = ChatMessageGrouping.Standalone,
                    isHighlighted = false
                )

                FileMessage(
                    modifier = Modifier.fillMaxWidth(),
                    message = ChatMessageUiModel.File(
                        id = UUID.randomUUID().toString(),
                        timestamp = 0L,
                        direction = ChatMessageUiModel.Direction.OUTGOING,
                        status = ChatMessageUiModel.Status.SEEN,
                        fileName = "Long Document Name Very Very Long.pdf",
                        size = 1_250_000L.bytes,
                        thumbnailUri = null,
                        text = null,
                        origin = ChatMessageOrigin.User,
                        uri = "".toUri()
                    ),
                    showTimestamp = true,
                    grouping = ChatMessageGrouping.Standalone,
                    isHighlighted = false
                )
            }
        }
    }
}
