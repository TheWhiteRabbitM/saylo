package io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.compose.components.input

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import io.paritytech.polkadotapp.common.utils.logFailure
import io.paritytech.polkadotapp.design.components.button.default.PolkadotTextButton
import io.paritytech.polkadotapp.design.components.spacer.VerticalSpacer
import io.paritytech.polkadotapp.design.components.text.NovaText
import io.paritytech.polkadotapp.design.theme.PolkadotTheme
import io.paritytech.polkadotapp.feature_chats_impl.domain.telegram.TelegramPauseReason
import io.paritytech.polkadotapp.common.R as RCommon

private val USERNAME_FORMAT = Regex("[A-Za-z0-9_]+")

@Composable
internal fun ChatFooterTelegramPaused(reason: TelegramPauseReason, name: String, telegramUsername: String?) {
    val uriHandler = LocalUriHandler.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = PolkadotTheme.spacings.large, vertical = PolkadotTheme.spacings.mediumIncreased),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        NovaText(
            text = when (reason) {
                TelegramPauseReason.WAITING_FOR_THEM -> stringResource(RCommon.string.telegram_paused_waiting, name)
                TelegramPauseReason.NO_PERMISSION -> stringResource(RCommon.string.telegram_paused_permission)
                TelegramPauseReason.DISCONNECTED -> stringResource(RCommon.string.telegram_paused_disconnected)
            },
            style = PolkadotTheme.typography.body.medium,
            color = PolkadotTheme.colors.fg.secondary,
            textAlign = TextAlign.Center,
        )
        if (telegramUsername != null && USERNAME_FORMAT.matches(telegramUsername)) {
            VerticalSpacer { small }
            PolkadotTextButton(
                modifier = Modifier.fillMaxWidth(),
                text = stringResource(RCommon.string.telegram_open),
                onClick = {
                    // Opens only the Telegram app, never a browser that would learn whom the user writes to.
                    runCatching { uriHandler.openUri("tg://resolve?domain=$telegramUsername") }.logFailure("Telegram app not opened")
                },
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun ChatFooterTelegramPausedPreview() {
    PolkadotTheme {
        ChatFooterTelegramPaused(reason = TelegramPauseReason.WAITING_FOR_THEM, name = "Anna", telegramUsername = "anna")
    }
}
