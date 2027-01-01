package io.paritytech.polkadotapp.feature_chats_impl.presentation.list.compose.components

import io.paritytech.polkadotapp.feature_chats_impl.presentation.telegram.TelegramLabel
import io.paritytech.polkadotapp.common.R as RCommon
import androidx.compose.ui.res.stringResource
import io.paritytech.polkadotapp.design.components.icon.vectors.Pin
import io.paritytech.polkadotapp.feature_chats_impl.presentation.common.SayLoContactBadge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.paritytech.polkadotapp.design.components.icon.NovaIcon
import io.paritytech.polkadotapp.design.components.icon.NovaIcons
import io.paritytech.polkadotapp.design.components.icon.vectors.SpeakerXMark
import io.paritytech.polkadotapp.design.components.text.NovaText
import io.paritytech.polkadotapp.design.theme.PolkadotTheme

private val MuteIconSize = 20.dp
private val PinIconSize = 16.dp

@Composable
internal fun ChatItemHeader(
    title: String,
    timestamp: String,
    usesSayLo: Boolean,
    isTelegram: Boolean,
    isMuted: Boolean,
    isPinned: Boolean,
    hasUnread: Boolean,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(PolkadotTheme.spacings.small),
        verticalAlignment = Alignment.Bottom,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(PolkadotTheme.spacings.tiny),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NovaText(
                modifier = Modifier.weight(1f, fill = false),
                text = title,
                style = PolkadotTheme.typography.body.largeEmphasized,
                color = PolkadotTheme.colors.fg.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            if (usesSayLo) SayLoContactBadge()
            if (isTelegram) TelegramLabel()

            if (isMuted) {
                NovaIcon(
                    modifier = Modifier.size(MuteIconSize),
                    imageVector = NovaIcons.SpeakerXMark,
                    tint = PolkadotTheme.colors.fg.tertiary,
                )
            }
        }

        if (isPinned) {
            NovaIcon(
                modifier = Modifier
                    .size(PinIconSize)
                    .align(Alignment.CenterVertically),
                imageVector = NovaIcons.Pin,
                tint = PolkadotTheme.colors.fg.tertiary,
                contentDescription = stringResource(RCommon.string.chat_pinned),
            )
        }

        NovaText(
            text = timestamp,
            style = PolkadotTheme.typography.body.small,
            color = if (hasUnread) PolkadotTheme.colors.fg.link else PolkadotTheme.colors.fg.tertiary,
            maxLines = 1,
        )
    }
}
