package io.paritytech.polkadotapp.feature_settings_impl.presentation.telegram

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.paritytech.polkadotapp.common.presentation.privacy.SayLoProtectedWindow
import io.paritytech.polkadotapp.common.utils.FeatureOption
import io.paritytech.polkadotapp.common.utils.isEnabled
import io.paritytech.polkadotapp.design.components.bottomsheet.NovaModalBottomSheet
import io.paritytech.polkadotapp.design.components.icon.NovaIcons
import io.paritytech.polkadotapp.design.components.icon.vectors.Send
import io.paritytech.polkadotapp.design.components.menu.PolkadotMenuList
import io.paritytech.polkadotapp.design.components.spacer.VerticalSpacer
import io.paritytech.polkadotapp.feature_chats_api.domain.telegram.TelegramConnectionState
import io.paritytech.polkadotapp.feature_chats_api.domain.telegram.TelegramConnectionStep
import io.paritytech.polkadotapp.feature_settings_impl.presentation.common.SettingsMenuItem
import io.paritytech.polkadotapp.common.R as RCommon

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TelegramSection() {
    // Previews have no Hilt application to take the view model from.
    if (FeatureOption.TELEGRAM_CHATS.isEnabled && !LocalInspectionMode.current) {
        val viewModel = hiltViewModel<TelegramSettingsViewModel>()
        val connection by viewModel.connectionState.collectAsStateWithLifecycle()
        val setup by viewModel.setup.collectAsStateWithLifecycle()

        connection?.let { state ->
            Column {
                PolkadotMenuList(headerText = stringResource(RCommon.string.telegram_settings_section)) {
                    SettingsMenuItem(
                        icon = NovaIcons.Send,
                        title = stringResource(RCommon.string.telegram_settings_connect),
                        label = state.label(),
                        onClick = viewModel::onOpen,
                    )
                }
                VerticalSpacer { large }
            }

            NovaModalBottomSheet(isVisible = setup.isOpen, onDismissRequest = viewModel::onClose) {
                SayLoProtectedWindow(onLocked = viewModel::onClose)
                TelegramSetupContent(
                    connection = state,
                    setup = setup,
                    onConnect = viewModel::onConnect,
                    onConfirmProfile = viewModel::onConfirmProfile,
                    onRefuseProfile = viewModel::onRefuseProfile,
                    onForgetIgnored = viewModel::onForgetIgnored,
                    onDisconnect = viewModel::onDisconnect,
                )
            }
        }
    }
}

@Composable
private fun TelegramConnectionState.label(): String? = when (this) {
    TelegramConnectionState.NotConnected -> null
    is TelegramConnectionState.Connected -> {
        val currentStep = step
        when {
            problem != null -> stringResource(RCommon.string.telegram_settings_problem)
            currentStep is TelegramConnectionStep.Ready -> stringResource(RCommon.string.telegram_settings_connected, currentStep.profileName)
            else -> stringResource(RCommon.string.telegram_settings_to_finish)
        }
    }
}
