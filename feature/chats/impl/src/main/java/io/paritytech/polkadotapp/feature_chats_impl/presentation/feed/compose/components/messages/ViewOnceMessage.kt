package io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.compose.components.messages

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.paritytech.polkadotapp.design.components.button.default.PolkadotButton
import io.paritytech.polkadotapp.design.components.icon.NovaIcon
import io.paritytech.polkadotapp.design.components.icon.NovaIcons
import io.paritytech.polkadotapp.design.components.icon.vectors.PhotoSolid
import io.paritytech.polkadotapp.design.components.icon.vectors.VisibilityOffOutlined
import io.paritytech.polkadotapp.design.components.spacer.VerticalSpacer
import io.paritytech.polkadotapp.design.components.text.NovaText
import io.paritytech.polkadotapp.design.theme.PolkadotTheme
import io.paritytech.polkadotapp.feature_chats_api.presentation.model.ChatMessageGrouping
import io.paritytech.polkadotapp.feature_chats_api.presentation.model.ChatMessageSurfaceStyle
import io.paritytech.polkadotapp.feature_chats_api.presentation.model.ChatMessageUiModel
import io.paritytech.polkadotapp.feature_chats_api.presentation.transfer.FileTransferUiState
import io.paritytech.polkadotapp.feature_chats_api.presentation.transfer.LocalMultimediaMessageController
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.compose.components.messages.components.FlatMessageTimestamp
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.utils.LocalViewOnceOpener
import io.paritytech.polkadotapp.common.R as RCommon

/** A view-once message still covered: it says what is inside and opens on request. */
@Composable
internal fun ViewOnceMessage(
    modifier: Modifier = Modifier,
    message: ChatMessageUiModel,
    grouping: ChatMessageGrouping,
    showTimestamp: Boolean,
    customBubbleStyle: ChatMessageSurfaceStyle?,
) {
    val controller = LocalMultimediaMessageController.current
    val open = LocalViewOnceOpener.current
    val transferState by controller.observe(message.id).collectAsStateWithLifecycle(null)

    val media = message as? ChatMessageUiModel.Multimedia
    val isReady = media == null || media.isOpenable()
    val isDownloading = !isReady && transferState is FileTransferUiState.InProgress
    val surfaceStyle = customBubbleStyle ?: ChatMessageSurfaceStyle.default(message.direction)
    val textColor = surfaceStyle.textColor ?: message.direction.defaultTextColor

    ChatMessageContainer(
        modifier = modifier,
        message = message,
        grouping = grouping,
        isHighlighted = false,
        canBeReplied = false,
        onMessageAction = {},
        surfaceStyle = surfaceStyle,
    ) {
        Column(modifier = Modifier.padding(PolkadotTheme.spacings.extraMedium)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(PolkadotTheme.spacings.small)
            ) {
                NovaIcon(
                    modifier = Modifier.size(20.dp),
                    imageVector = if (media == null) NovaIcons.VisibilityOffOutlined else NovaIcons.PhotoSolid,
                    tint = textColor
                )
                NovaText(
                    text = stringResource(if (media == null) RCommon.string.view_once_label else RCommon.string.view_once_photo_label),
                    style = PolkadotTheme.typography.body.large,
                    color = textColor
                )
            }

            VerticalSpacer { tiny }

            NovaText(
                text = stringResource(RCommon.string.view_once_hint),
                style = PolkadotTheme.typography.body.small,
                color = textColor
            )

            VerticalSpacer { small }

            PolkadotButton(
                modifier = Modifier.fillMaxWidth(),
                loading = isDownloading,
                onClick = { if (isReady) open(message.id) else controller.redownload(message.id) }
            ) {
                NovaText(text = stringResource(if (isReady) RCommon.string.view_once_open else RCommon.string.view_once_download))
            }

            if (showTimestamp) {
                VerticalSpacer { tiny }

                FlatMessageTimestamp(message = message)
            }
        }
    }
}
