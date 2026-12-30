package io.paritytech.polkadotapp.feature_settings_impl.presentation.main

import android.os.Build
import dagger.hilt.android.lifecycle.HiltViewModel
import io.paritytech.polkadotapp.common.presentation.screens.BaseViewModel
import io.paritytech.polkadotapp.common.utils.FeatureOption
import io.paritytech.polkadotapp.common.utils.isEnabled
import io.paritytech.polkadotapp.common.utils.launchUnit
import io.paritytech.polkadotapp.common.utils.logFailure
import io.paritytech.polkadotapp.design.theme.AppThemeSelector
import io.paritytech.polkadotapp.designsystem.themes.PolkadotAppTheme
import io.paritytech.polkadotapp.feature_coinage_api.domain.recycling.RecyclingStrategyType
import io.paritytech.polkadotapp.feature_settings_impl.BuildConfig
import io.paritytech.polkadotapp.feature_settings_impl.SettingsRouter
import io.paritytech.polkadotapp.feature_settings_impl.domain.settings.SettingsInteractor
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val interactor: SettingsInteractor,
    appThemeSelector: AppThemeSelector,
    private val router: SettingsRouter
) : BaseViewModel() {
    private val isLanguageSettingsAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    private val observedBackupRow: Flow<Pair<Boolean, BackupRowUiState?>> = combine(
        interactor.observeIsBackupVisible(),
        interactor.observeBackupStatus(),
    ) { isVisible, status -> isVisible to status.getOrNull()?.toBackupRowUiState() }

    val state: StateFlow<SettingsUiState> = combine(
        observedBackupRow,
        interactor.subscribeHasBlockedContacts(),
        interactor.observePrivacyMode(),
        interactor.observePaymentsBackupStatus(),
        appThemeSelector.selectedTheme
    ) { (isBackupVisible, backupRow), hasBlockedUsers, privacyMode, paymentsBackupStatus, selectedTheme ->
        SettingsUiState(
            isDebug = BuildConfig.DEBUG,
            debugMenuEnabled = FeatureOption.DEBUG_MENU.isEnabled,
            // Like the backup, not there after the panic PIN.
            linkedDevicesEnabled = FeatureOption.LINKED_DEVICES.isEnabled && isBackupVisible,
            productSettingsEnabled = FeatureOption.PRODUCT_SETTINGS.isEnabled,
            isLanguageSettingsAvailable = isLanguageSettingsAvailable,
            selectedTheme = selectedTheme,
            // SayLo has no payments: the coin privacy mode and payments backup rows are not shown.
            privacyMode = null,
            paymentsBackupStatus = null,
            isBackupVisible = isBackupVisible,
            backupRow = backupRow,
            hasBlockedUsers = hasBlockedUsers
        )
    }
        .stateIn(
            scope = this,
            started = SharingStarted.Eagerly,
            initialValue = SettingsUiState(
                isDebug = BuildConfig.DEBUG,
                debugMenuEnabled = FeatureOption.DEBUG_MENU.isEnabled,
                linkedDevicesEnabled = false,
                productSettingsEnabled = FeatureOption.PRODUCT_SETTINGS.isEnabled,
                isLanguageSettingsAvailable = isLanguageSettingsAvailable,
                selectedTheme = PolkadotAppTheme.DEFAULT,
                privacyMode = null,
                paymentsBackupStatus = null,
                isBackupVisible = false,
                backupRow = null,
                hasBlockedUsers = false
            )
        )

    fun onPrivacyModeSelected(mode: RecyclingStrategyType) = launchUnit {
        interactor.setPrivacyMode(mode)
            .logFailure("Failed to change payment privacy mode")
    }

    fun onBackupClick() {
        router.openBackup()
    }

    fun onLinkedDevicesClick() {
        router.openLinkedDevices()
    }

    fun onLegalAndSupportClick() {
        router.openLegalAndSupport()
    }

    fun onProductsClick() {
        router.openProductSettings()
    }

    fun onBlockedUsersClick() {
        router.openBlockedUsers()
    }

    fun onNotificationsClick() {
        router.openNotificationSettings()
    }

    fun onLanguageClick() {
        router.openLanguageSettings()
    }

    fun onThemeClick() {
        router.openThemes()
    }

    fun onDebugMenuClick() {
        router.openDebugMenu()
    }
}
