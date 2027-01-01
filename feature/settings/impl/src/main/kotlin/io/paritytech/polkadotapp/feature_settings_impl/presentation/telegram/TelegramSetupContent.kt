package io.paritytech.polkadotapp.feature_settings_impl.presentation.telegram

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import io.paritytech.polkadotapp.common.presentation.privacy.IncognitoKeyboard
import io.paritytech.polkadotapp.design.components.button.common.PolkadotButtonStyle
import io.paritytech.polkadotapp.design.components.button.default.PolkadotTextButton
import io.paritytech.polkadotapp.design.components.text.NovaText
import io.paritytech.polkadotapp.design.components.text.PolkadotInputField
import io.paritytech.polkadotapp.design.theme.PolkadotTheme
import io.paritytech.polkadotapp.feature_chats_api.domain.telegram.TelegramConnectionState
import io.paritytech.polkadotapp.feature_chats_api.domain.telegram.TelegramConnectionStep
import io.paritytech.polkadotapp.feature_chats_api.domain.telegram.TelegramProblem
import io.paritytech.polkadotapp.common.R as RCommon

@Composable
internal fun TelegramSetupContent(
    connection: TelegramConnectionState,
    setup: TelegramSetupUiState,
    onConnect: (String) -> Unit,
    onConfirmProfile: () -> Unit,
    onRefuseProfile: () -> Unit,
    onForgetIgnored: () -> Unit,
    onDisconnect: (deleteChats: Boolean) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(PolkadotTheme.spacings.large),
        verticalArrangement = Arrangement.spacedBy(PolkadotTheme.spacings.large),
    ) {
        Title(stringResource(RCommon.string.telegram_connect_title))
        Body(stringResource(RCommon.string.telegram_connect_privacy), PolkadotTheme.colors.fg.error)

        when (connection) {
            TelegramConnectionState.NotConnected -> ConnectContent(setup = setup, onConnect = onConnect)
            is TelegramConnectionState.Connected -> ConnectedContent(
                connection = connection,
                onConfirmProfile = onConfirmProfile,
                onRefuseProfile = onRefuseProfile,
                onForgetIgnored = onForgetIgnored,
                onDisconnect = onDisconnect,
            )
        }
    }
}

@Composable
private fun ConnectContent(setup: TelegramSetupUiState, onConnect: (String) -> Unit) {
    // Not saved with the screen's state, which Android writes to the disk as it is.
    var token by remember { mutableStateOf("") }

    Body(stringResource(RCommon.string.telegram_connect_steps))
    IncognitoKeyboard {
        PolkadotInputField(
            modifier = Modifier
                .fillMaxWidth()
                .clip(PolkadotTheme.shapes.large)
                .background(PolkadotTheme.colors.bg.surface.nested)
                .padding(PolkadotTheme.spacings.large),
            value = token,
            onValueChange = { token = it.trim() },
            enabled = !setup.isWorking,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
            placeholder = {
                NovaText(text = stringResource(RCommon.string.telegram_connect_token), color = PolkadotTheme.colors.fg.tertiary)
            },
        )
    }
    setup.error?.let { error ->
        Body(
            text = when (error) {
                TelegramSetupError.INVALID_TOKEN -> stringResource(RCommon.string.telegram_connect_invalid)
                TelegramSetupError.NO_NETWORK -> stringResource(RCommon.string.telegram_connect_no_network)
            },
            color = PolkadotTheme.colors.fg.error,
        )
    }
    PolkadotTextButton(
        modifier = Modifier.fillMaxWidth(),
        text = stringResource(RCommon.string.telegram_connect_button),
        enabled = token.isNotEmpty(),
        loading = setup.isWorking,
        onClick = { onConnect(token) },
    )
}

@Composable
private fun ConnectedContent(
    connection: TelegramConnectionState.Connected,
    onConfirmProfile: () -> Unit,
    onRefuseProfile: () -> Unit,
    onForgetIgnored: () -> Unit,
    onDisconnect: (deleteChats: Boolean) -> Unit,
) {
    var isDisconnecting by remember { mutableStateOf(false) }

    connection.problem?.let { Body(it.text(), PolkadotTheme.colors.fg.error) }

    when (val step = connection.step) {
        TelegramConnectionStep.SecretaryModeOff -> Body(stringResource(RCommon.string.telegram_step_secretary, connection.botUsername))
        TelegramConnectionStep.WaitingForProfile -> Body(stringResource(RCommon.string.telegram_step_waiting, connection.botUsername))
        is TelegramConnectionStep.ConfirmProfile -> ConfirmProfileContent(
            profileName = step.profileName,
            onConfirm = onConfirmProfile,
            onRefuse = onRefuseProfile,
        )
        is TelegramConnectionStep.Ready -> ReadyContent(step)
    }

    if (connection.hasIgnoredPeople) {
        PolkadotTextButton(
            modifier = Modifier.fillMaxWidth(),
            style = PolkadotButtonStyle.secondary(),
            text = stringResource(RCommon.string.telegram_ignored_again),
            onClick = onForgetIgnored,
        )
    }

    if (isDisconnecting) {
        DisconnectContent(onDisconnect = onDisconnect, onCancel = { isDisconnecting = false })
    } else {
        PolkadotTextButton(
            modifier = Modifier.fillMaxWidth(),
            style = PolkadotButtonStyle.ghost(),
            text = stringResource(RCommon.string.telegram_disconnect),
            onClick = { isDisconnecting = true },
        )
    }
}

@Composable
private fun ConfirmProfileContent(profileName: String, onConfirm: () -> Unit, onRefuse: () -> Unit) {
    Title(stringResource(RCommon.string.telegram_step_confirm_title))
    Body(stringResource(RCommon.string.telegram_step_confirm, profileName))
    PolkadotTextButton(
        modifier = Modifier.fillMaxWidth(),
        text = stringResource(RCommon.string.telegram_step_confirm_yes),
        onClick = onConfirm,
    )
    PolkadotTextButton(
        modifier = Modifier.fillMaxWidth(),
        style = PolkadotButtonStyle.secondary(),
        text = stringResource(RCommon.string.telegram_step_confirm_no),
        onClick = onRefuse,
    )
}

@Composable
private fun ReadyContent(step: TelegramConnectionStep.Ready) {
    Body(stringResource(RCommon.string.telegram_step_ready, step.profileName))
    if (!step.canReply) Body(stringResource(RCommon.string.telegram_rights_missing), PolkadotTheme.colors.fg.error)
    if (step.hasNeedlessRights) Body(stringResource(RCommon.string.telegram_rights_needless), PolkadotTheme.colors.fg.error)
}

@Composable
private fun DisconnectContent(onDisconnect: (deleteChats: Boolean) -> Unit, onCancel: () -> Unit) {
    Title(stringResource(RCommon.string.telegram_disconnect_title))
    Body(stringResource(RCommon.string.telegram_disconnect_text))
    PolkadotTextButton(
        modifier = Modifier.fillMaxWidth(),
        style = PolkadotButtonStyle.secondary(),
        text = stringResource(RCommon.string.telegram_disconnect_keep),
        onClick = { onDisconnect(false) },
    )
    PolkadotTextButton(
        modifier = Modifier.fillMaxWidth(),
        style = PolkadotButtonStyle.destructive(),
        text = stringResource(RCommon.string.telegram_disconnect_delete),
        onClick = { onDisconnect(true) },
    )
    PolkadotTextButton(
        modifier = Modifier.fillMaxWidth(),
        style = PolkadotButtonStyle.ghost(),
        text = stringResource(RCommon.string.common_cancel),
        onClick = onCancel,
    )
}

@Composable
private fun TelegramProblem.text(): String = when (this) {
    TelegramProblem.NO_NETWORK -> stringResource(RCommon.string.telegram_problem_network)
    TelegramProblem.TOKEN_REFUSED -> stringResource(RCommon.string.telegram_problem_token)
    TelegramProblem.USED_ELSEWHERE -> stringResource(RCommon.string.telegram_problem_elsewhere)
}

@Composable
private fun Title(text: String) {
    NovaText(text = text, style = PolkadotTheme.typography.title.medium, color = PolkadotTheme.colors.fg.primary)
}

@Composable
private fun Body(text: String, color: Color = PolkadotTheme.colors.fg.secondary) {
    NovaText(text = text, style = PolkadotTheme.typography.body.medium, color = color)
}

@Preview(showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun TelegramSetupContentPreview() {
    PolkadotTheme {
        TelegramSetupContent(
            connection = TelegramConnectionState.NotConnected,
            setup = TelegramSetupUiState(isOpen = true, isWorking = false, error = null),
            onConnect = {},
            onConfirmProfile = {},
            onRefuseProfile = {},
            onForgetIgnored = {},
            onDisconnect = {},
        )
    }
}
