package io.paritytech.polkadotapp.feature_chats_impl.presentation.telegram

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.paritytech.polkadotapp.design.components.button.common.PolkadotButtonStyle
import io.paritytech.polkadotapp.design.components.button.default.PolkadotTextButton
import io.paritytech.polkadotapp.design.components.spacer.VerticalSpacer
import io.paritytech.polkadotapp.design.components.text.NovaText
import io.paritytech.polkadotapp.design.theme.PolkadotTheme
import io.paritytech.polkadotapp.feature_chats_impl.presentation.groups.compose.SayLoFullScreenDialog
import io.paritytech.polkadotapp.common.R as RCommon

/** Above every screen: no Telegram message is shown before the user has read that the chat is not private. */
@Composable
fun TelegramNewPersonHost() {
    val viewModel = hiltViewModel<TelegramNewPersonViewModel>()
    val person by viewModel.person.collectAsStateWithLifecycle()

    person?.let { shown ->
        key(shown.roomId) {
            SayLoFullScreenDialog(
                title = stringResource(RCommon.string.telegram_person_title),
                onDismiss = { viewModel.onPostpone(shown) },
            ) {
                TelegramNewPersonContent(
                    name = shown.name,
                    onOpen = { viewModel.onOpen(shown) },
                    onIgnore = { viewModel.onIgnore(shown) },
                )
            }
        }
    }
}

@Composable
private fun TelegramNewPersonContent(
    name: String,
    onOpen: () -> Unit,
    onIgnore: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(PolkadotTheme.spacings.large),
    ) {
        NovaText(
            text = stringResource(RCommon.string.telegram_person_text, name),
            style = PolkadotTheme.typography.body.large,
            color = PolkadotTheme.colors.fg.primary,
        )
        VerticalSpacer { large }
        NovaText(
            text = stringResource(RCommon.string.telegram_person_reply),
            style = PolkadotTheme.typography.body.large,
            color = PolkadotTheme.colors.fg.secondary,
        )
        VerticalSpacer { large }
        PolkadotTextButton(
            modifier = Modifier.fillMaxWidth(),
            text = stringResource(RCommon.string.telegram_person_open),
            onClick = onOpen,
        )
        VerticalSpacer { small }
        PolkadotTextButton(
            modifier = Modifier.fillMaxWidth(),
            style = PolkadotButtonStyle.ghost(),
            text = stringResource(RCommon.string.telegram_person_ignore),
            onClick = onIgnore,
        )
    }
}
