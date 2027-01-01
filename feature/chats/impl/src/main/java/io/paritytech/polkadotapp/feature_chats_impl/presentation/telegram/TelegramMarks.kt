package io.paritytech.polkadotapp.feature_chats_impl.presentation.telegram

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import io.paritytech.polkadotapp.design.components.text.NovaText
import io.paritytech.polkadotapp.design.theme.PolkadotTheme
import io.paritytech.polkadotapp.common.R as RCommon

/** Always above the messages of a Telegram chat, so it is never mistaken for a private one. */
@Composable
internal fun TelegramChatBanner() {
    NovaText(
        modifier = Modifier
            .fillMaxWidth()
            .background(PolkadotTheme.colors.bg.surface.container)
            .padding(horizontal = PolkadotTheme.spacings.large, vertical = PolkadotTheme.spacings.small),
        text = stringResource(RCommon.string.telegram_chat_banner),
        style = PolkadotTheme.typography.body.medium,
        color = PolkadotTheme.colors.fg.error,
        textAlign = TextAlign.Center,
    )
}

@Composable
internal fun TelegramLabel() {
    NovaText(
        modifier = Modifier
            .clip(PolkadotTheme.shapes.full)
            .background(PolkadotTheme.colors.bg.surface.nested)
            .padding(horizontal = PolkadotTheme.spacings.small),
        text = stringResource(RCommon.string.telegram_chat_label),
        style = PolkadotTheme.typography.body.small,
        color = PolkadotTheme.colors.fg.secondary,
        maxLines = 1,
    )
}
