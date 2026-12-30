package io.paritytech.polkadotapp.feature_settings_impl.presentation.privacy

import io.paritytech.polkadotapp.tools_authentication_api.domain.BiometricsService
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.stateIn
import io.paritytech.polkadotapp.common.domain.privacy.SayLoSessionMode
import dagger.hilt.android.lifecycle.HiltViewModel
import io.paritytech.polkadotapp.common.domain.privacy.SayLoPinKind
import io.paritytech.polkadotapp.common.domain.privacy.SayLoPrivacy
import io.paritytech.polkadotapp.common.domain.privacy.SayLoPrivacySettings
import io.paritytech.polkadotapp.common.presentation.screens.BaseViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

@HiltViewModel
class PrivacySettingsViewModel @Inject constructor(
    private val privacy: SayLoPrivacy,
    private val biometricsService: BiometricsService,
) : BaseViewModel() {
    // Under the panic PIN the screen must look like a plain locked app: no trace of the other PINs, nothing to switch off.
    val settings: StateFlow<SayLoPrivacySettings> = privacy.shownSettings
        .stateIn(viewModelScope, SharingStarted.Eagerly, privacy.currentShownSettings())

    private val openedWith = MutableStateFlow<SayLoPinKind?>(null)

    /** The lock's own settings show only after a PIN: SayLo may be open in somebody else's hands. */
    val isLockSettingsOpen: StateFlow<Boolean> = openedWith.map { it != null }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    init {
        viewModelScope.launch {
            privacy.mode.drop(1).collect { closeLockSettings() }
        }
    }

    private val isDecoy get() = privacy.mode.value == SayLoSessionMode.DECOY

    fun onScreenShieldClick() = privacy.setScreenShield(!settings.value.screenShield)

    fun onIncognitoKeyboardClick() = privacy.setIncognitoKeyboard(!settings.value.incognitoKeyboard)

    fun setInstantNotifications(enabled: Boolean) = privacy.setInstantNotifications(enabled)

    fun onAnnounceSayLoClick() = privacy.setAnnounceSayLo(!settings.value.announceSayLo)

    fun onCheckUpdatesClick() = privacy.setCheckUpdates(!settings.value.checkUpdates)

    fun openLockSettings(pin: String): Boolean {
        val accepted = if (isDecoy) setOf(SayLoPinKind.PANIC) else setOf(SayLoPinKind.MAIN, SayLoPinKind.HIDDEN)
        val confirmed = privacy.confirmPin(pin, accepted)
        if (confirmed != null) openedWith.value = confirmed
        return confirmed != null
    }

    fun closeLockSettings() {
        openedWith.value = null
    }

    /** Only their own PIN may bring the hidden chats back to the list. */
    fun needsHiddenPin(): Boolean = settings.value.hasHiddenPin && openedWith.value != SayLoPinKind.HIDDEN

    fun confirmHiddenPin(pin: String): Boolean = privacy.confirmPin(pin, setOf(SayLoPinKind.HIDDEN)) != null

    fun onBiometricClick() {
        if (!canChangeLock()) return
        val enable = !settings.value.biometricUnlock
        if (isDecoy) {
            privacy.changeDecoySettings { it.copy(biometricUnlock = enable) }
        } else {
            if (enable) biometricsService.trustEnrolledBiometrics()
            privacy.setBiometricUnlock(enable)
        }
    }

    fun onLockAfterClick() {
        if (!canChangeLock()) return
        val options = LOCK_AFTER_OPTIONS
        val next = options[(options.indexOf(settings.value.lockAfterSeconds) + 1) % options.size]
        if (isDecoy) privacy.changeDecoySettings { it.copy(lockAfterSeconds = next) } else privacy.setLockAfterSeconds(next)
    }

    fun disableAppLock() {
        if (!canChangeLock()) return
        if (isDecoy) privacy.changeDecoySettings { it.copy(appLock = false) } else privacy.setAppLock(false)
        closeLockSettings()
    }

    fun removePin(kind: SayLoPinKind) {
        if (!canChangeLock()) return
        if (isDecoy) privacy.changeDecoySettings { it.withPin(kind, isSet = false) } else privacy.setPin(kind, null)
    }

    private fun canChangeLock() = openedWith.value != null

    private fun SayLoPrivacySettings.withPin(kind: SayLoPinKind, isSet: Boolean) = when (kind) {
        SayLoPinKind.MAIN -> copy(appLock = isSet)
        SayLoPinKind.HIDDEN -> copy(hasHiddenPin = isSet)
        SayLoPinKind.PANIC -> copy(hasPanicPin = isSet)
    }

    /** Returns false when the PIN is already used for another purpose. */
    fun savePin(kind: SayLoPinKind, pin: String): Boolean {
        if (isDecoy) {
            privacy.changeDecoySettings { it.withPin(kind, isSet = true) }
            return true
        }
        if (!privacy.setPin(kind, pin)) return false
        if (kind == SayLoPinKind.MAIN) privacy.setAppLock(true)
        return true
    }

    fun lockNow() = privacy.lockNow()

    companion object {
        val LOCK_AFTER_OPTIONS = listOf(0, 60, 300, 1800)
    }
}
