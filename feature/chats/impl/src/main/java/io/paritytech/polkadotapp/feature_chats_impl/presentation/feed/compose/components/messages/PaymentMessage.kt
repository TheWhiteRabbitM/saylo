package io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.compose.components.messages

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.paritytech.polkadotapp.common.R as RCommon
import io.paritytech.polkadotapp.design.components.text.NovaText
import io.paritytech.polkadotapp.design.theme.PolkadotTheme
import io.paritytech.polkadotapp.design.theme.SayLoChatColors
import io.paritytech.polkadotapp.feature_chats_api.presentation.common.getMaxMessageWidth
import io.paritytech.polkadotapp.feature_chats_api.presentation.model.ChatMessageGrouping
import io.paritytech.polkadotapp.feature_chats_api.presentation.model.ChatMessageSurfaceStyle
import io.paritytech.polkadotapp.feature_chats_api.presentation.model.ChatMessageUiModel
import io.paritytech.polkadotapp.feature_chats_api.presentation.model.MessageAction
import io.paritytech.polkadotapp.feature_chats_api.presentation.model.MessageLayoutInfo

private val NoticeMaxWidth = 260.dp

/** SayLo is chat only: a payment sent from another app is announced, never collected or taken back here. */
@Composable
fun PaymentMessage(
    modifier: Modifier = Modifier,
    message: ChatMessageUiModel.CoinagePayment,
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
        surfaceStyle = customBubbleStyle ?: ChatMessageSurfaceStyle.default(message.direction),
    ) {
        val isIncoming = message.direction == ChatMessageUiModel.Direction.INCOMING

        Column(
            modifier = Modifier
                .widthIn(max = minOf(NoticeMaxWidth, getMaxMessageWidth()))
                .padding(PolkadotTheme.spacings.extraMedium),
            verticalArrangement = Arrangement.spacedBy(PolkadotTheme.spacings.tiny),
        ) {
            NovaText(
                text = stringResource(RCommon.string.chat_payment_notice_title),
                style = PolkadotTheme.typography.body.mediumEmphasized,
                color = if (isIncoming) PolkadotTheme.colors.fg.primary else SayLoChatColors.onOutgoing,
            )
            NovaText(
                text = stringResource(
                    if (isIncoming) RCommon.string.chat_payment_notice_incoming else RCommon.string.chat_payment_notice_outgoing
                ),
                style = PolkadotTheme.typography.body.medium,
                color = if (isIncoming) PolkadotTheme.colors.fg.secondary else SayLoChatColors.onOutgoingSecondary,
            )
        }
    }
}
