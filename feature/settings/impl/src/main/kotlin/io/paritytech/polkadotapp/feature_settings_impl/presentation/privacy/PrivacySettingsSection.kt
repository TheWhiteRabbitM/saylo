package io.paritytech.polkadotapp.feature_settings_impl.presentation.privacy

import io.paritytech.polkadotapp.feature_settings_api.presentation.privacy.PinCheckDialog
import io.paritytech.polkadotapp.design.components.icon.vectors.CheckCircleFilled
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.paritytech.polkadotapp.common.R as RCommon
import io.paritytech.polkadotapp.common.domain.privacy.SayLoPinKind
import io.paritytech.polkadotapp.design.components.icon.NovaIcons
import io.paritytech.polkadotapp.design.components.icon.vectors.Bolt
import io.paritytech.polkadotapp.design.components.icon.vectors.Clock
import io.paritytech.polkadotapp.design.components.icon.vectors.DottedLock
import io.paritytech.polkadotapp.design.components.icon.vectors.Fingerprint
import io.paritytech.polkadotapp.design.components.icon.vectors.Keyboard
import io.paritytech.polkadotapp.design.components.icon.vectors.Lock
import io.paritytech.polkadotapp.design.components.icon.vectors.ShieldBroken
import io.paritytech.polkadotapp.design.components.icon.vectors.ShieldLock
import io.paritytech.polkadotapp.design.components.menu.PolkadotMenuList
import io.paritytech.polkadotapp.design.components.spacer.VerticalSpacer
import io.paritytech.polkadotapp.design.components.text.NovaText
import io.paritytech.polkadotapp.design.theme.PolkadotTheme
import io.paritytech.polkadotapp.feature_settings_impl.presentation.common.SettingsMenuItem

@Composable
internal fun PrivacySettingsSection() {
    val viewModel = hiltViewModel<PrivacySettingsViewModel>()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val askForBackgroundAccess = rememberBackgroundAccessRequest()
    val isLockSettingsOpen by viewModel.isLockSettingsOpen.collectAsStateWithLifecycle()
    var pinSetup by remember { mutableStateOf<SayLoPinKind?>(null) }
    var pinCheck by remember { mutableStateOf<PinCheck?>(null) }

    DisposableEffect(viewModel) {
        onDispose { viewModel.closeLockSettings() }
    }

    val on = stringResource(RCommon.string.privacy_on)
    val off = stringResource(RCommon.string.privacy_off)
    val set = stringResource(RCommon.string.privacy_pin_set)
    val notSet = stringResource(RCommon.string.settings_visible_name_not_set)

    Column {
        PolkadotMenuList(headerText = stringResource(RCommon.string.privacy_section)) {
            SettingsMenuItem(
                icon = NovaIcons.Bolt,
                title = stringResource(RCommon.string.privacy_instant_notifications),
                label = if (settings.instantNotifications) on else off,
                onClick = {
                    val enable = !settings.instantNotifications
                    viewModel.setInstantNotifications(enable)
                    if (enable) askForBackgroundAccess()
                },
            )
            SettingsMenuItem(
                icon = NovaIcons.ShieldLock,
                title = stringResource(RCommon.string.privacy_screen_shield),
                label = if (settings.screenShield) on else off,
                onClick = viewModel::onScreenShieldClick,
            )
            SettingsMenuItem(
                icon = NovaIcons.Keyboard,
                title = stringResource(RCommon.string.privacy_incognito_keyboard),
                label = if (settings.incognitoKeyboard) on else off,
                onClick = viewModel::onIncognitoKeyboardClick,
            )
            SettingsMenuItem(
                icon = NovaIcons.CheckCircleFilled,
                title = stringResource(RCommon.string.privacy_announce_saylo),
                label = if (settings.announceSayLo) on else off,
                onClick = viewModel::onAnnounceSayLoClick,
            )
            SettingsMenuItem(
                icon = NovaIcons.Clock,
                title = stringResource(RCommon.string.privacy_check_updates),
                label = if (settings.checkUpdates) on else off,
                onClick = viewModel::onCheckUpdatesClick,
            )
            SettingsMenuItem(
                icon = NovaIcons.Lock,
                title = stringResource(RCommon.string.privacy_app_lock),
                label = if (settings.appLock) on else off,
                onClick = {
                    when {
                        !settings.appLock -> pinSetup = SayLoPinKind.MAIN
                        isLockSettingsOpen -> viewModel.closeLockSettings()
                        else -> pinCheck = PinCheck.OPEN_SETTINGS
                    }
                },
            )
            if (settings.appLock && isLockSettingsOpen) {
                SettingsMenuItem(
                    icon = NovaIcons.Clock,
                    title = stringResource(RCommon.string.privacy_lock_after),
                    label = lockAfterLabel(settings.lockAfterSeconds),
                    onClick = viewModel::onLockAfterClick,
                )
                SettingsMenuItem(
                    icon = NovaIcons.Fingerprint,
                    title = stringResource(RCommon.string.privacy_unlock_biometric),
                    label = if (settings.biometricUnlock) on else off,
                    onClick = viewModel::onBiometricClick,
                )
                SettingsMenuItem(
                    icon = NovaIcons.DottedLock,
                    title = stringResource(RCommon.string.privacy_hidden_pin),
                    label = if (settings.hasHiddenPin) set else notSet,
                    onClick = {
                        when {
                            !settings.hasHiddenPin -> pinSetup = SayLoPinKind.HIDDEN
                            viewModel.needsHiddenPin() -> pinCheck = PinCheck.REMOVE_HIDDEN_PIN
                            else -> viewModel.removePin(SayLoPinKind.HIDDEN)
                        }
                    },
                )
                SettingsMenuItem(
                    icon = NovaIcons.ShieldBroken,
                    title = stringResource(RCommon.string.privacy_panic_pin),
                    label = if (settings.hasPanicPin) set else notSet,
                    onClick = {
                        if (settings.hasPanicPin) viewModel.removePin(SayLoPinKind.PANIC) else pinSetup = SayLoPinKind.PANIC
                    },
                )
                SettingsMenuItem(
                    icon = NovaIcons.Lock,
                    title = stringResource(RCommon.string.privacy_turn_off_lock),
                    onClick = { if (viewModel.needsHiddenPin()) pinCheck = PinCheck.TURN_OFF_LOCK else viewModel.disableAppLock() },
                )
            }
            if (settings.appLock) {
                SettingsMenuItem(
                    icon = NovaIcons.Lock,
                    title = stringResource(RCommon.string.privacy_lock_now),
                    onClick = viewModel::lockNow,
                )
            }
        }
        VerticalSpacer { medium }
        NovaText(
            modifier = Modifier.padding(horizontal = PolkadotTheme.spacings.tiny),
            text = stringResource(RCommon.string.privacy_instant_notifications_description),
            style = PolkadotTheme.typography.body.small,
            color = PolkadotTheme.colors.fg.tertiary,
        )
        VerticalSpacer { small }
        NovaText(
            modifier = Modifier.padding(horizontal = PolkadotTheme.spacings.tiny),
            text = stringResource(RCommon.string.privacy_saylo_traces_description),
            style = PolkadotTheme.typography.body.small,
            color = PolkadotTheme.colors.fg.tertiary,
        )
    }

    pinSetup?.let { kind ->
        PinSetupDialog(
            title = stringResource(
                when (kind) {
                    SayLoPinKind.MAIN -> RCommon.string.privacy_app_lock
                    SayLoPinKind.HIDDEN -> RCommon.string.privacy_hidden_pin
                    SayLoPinKind.PANIC -> RCommon.string.privacy_panic_pin
                }
            ),
            description = stringResource(
                when (kind) {
                    SayLoPinKind.MAIN -> RCommon.string.privacy_main_pin_description
                    SayLoPinKind.HIDDEN -> RCommon.string.privacy_hidden_pin_description
                    SayLoPinKind.PANIC -> RCommon.string.privacy_panic_pin_description
                }
            ),
            onPinChosen = { pin -> viewModel.savePin(kind, pin) },
            onDismiss = { pinSetup = null },
        )
    }

    pinCheck?.let { check ->
        PinCheckDialog(
            title = stringResource(
                when (check) {
                    PinCheck.OPEN_SETTINGS -> RCommon.string.privacy_app_lock
                    PinCheck.REMOVE_HIDDEN_PIN, PinCheck.TURN_OFF_LOCK -> RCommon.string.privacy_hidden_pin
                }
            ),
            description = stringResource(
                when (check) {
                    PinCheck.OPEN_SETTINGS -> RCommon.string.privacy_pin_check_description
                    PinCheck.REMOVE_HIDDEN_PIN, PinCheck.TURN_OFF_LOCK -> RCommon.string.privacy_hidden_pin_check_description
                }
            ),
            checkPin = { pin ->
                when (check) {
                    PinCheck.OPEN_SETTINGS -> viewModel.openLockSettings(pin)
                    PinCheck.REMOVE_HIDDEN_PIN, PinCheck.TURN_OFF_LOCK -> viewModel.confirmHiddenPin(pin)
                }
            },
            onConfirmed = {
                when (check) {
                    PinCheck.OPEN_SETTINGS -> Unit
                    PinCheck.REMOVE_HIDDEN_PIN -> viewModel.removePin(SayLoPinKind.HIDDEN)
                    PinCheck.TURN_OFF_LOCK -> viewModel.disableAppLock()
                }
                pinCheck = null
            },
            onDismiss = { pinCheck = null },
        )
    }
}

private enum class PinCheck { OPEN_SETTINGS, REMOVE_HIDDEN_PIN, TURN_OFF_LOCK }

@Composable
private fun lockAfterLabel(seconds: Int): String = when (seconds) {
    0 -> stringResource(RCommon.string.privacy_lock_immediately)
    60 -> stringResource(RCommon.string.privacy_lock_1_min)
    300 -> stringResource(RCommon.string.privacy_lock_5_min)
    else -> stringResource(RCommon.string.privacy_lock_30_min)
}
