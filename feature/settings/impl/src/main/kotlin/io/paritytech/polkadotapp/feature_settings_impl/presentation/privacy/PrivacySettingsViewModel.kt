package io.paritytech.polkadotapp.feature_settings_impl.presentation.privacy

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.combine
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
) : BaseViewModel() {
    // Under the panic PIN the screen must look like a plain locked app: no trace of the other PINs, nothing to switch off.
    val settings: StateFlow<SayLoPrivacySettings> = combine(privacy.settings, privacy.mode) { settings, mode ->
        if (mode == SayLoSessionMode.DECOY) settings.copy(hasHiddenPin = false, hasPanicPin = false) else settings
    }.stateIn(viewModelScope, SharingStarted.Eagerly, privacy.settings.value)

    private val isDecoy get() = privacy.mode.value == SayLoSessionMode.DECOY

    fun onScreenShieldClick() = privacy.setScreenShield(!settings.value.screenShield)

    fun onIncognitoKeyboardClick() = privacy.setIncognitoKeyboard(!settings.value.incognitoKeyboard)

    fun setInstantNotifications(enabled: Boolean) = privacy.setInstantNotifications(enabled)

    fun onAnnounceSayLoClick() = privacy.setAnnounceSayLo(!settings.value.announceSayLo)

    fun onCheckUpdatesClick() = privacy.setCheckUpdates(!settings.value.checkUpdates)

    fun onBiometricClick() {
        if (!isDecoy) privacy.setBiometricUnlock(!settings.value.biometricUnlock)
    }

    fun onLockAfterClick() {
        if (isDecoy) return
        val options = LOCK_AFTER_OPTIONS
        val next = options[(options.indexOf(settings.value.lockAfterSeconds) + 1) % options.size]
        privacy.setLockAfterSeconds(next)
    }

    fun disableAppLock() {
        if (!isDecoy) privacy.setAppLock(false)
    }

    fun removePin(kind: SayLoPinKind) {
        if (isDecoy) return
        privacy.setPin(kind, null)
    }

    /** Returns false when the PIN is already used for another purpose. */
    fun savePin(kind: SayLoPinKind, pin: String): Boolean {
        if (isDecoy) return true
        if (!privacy.setPin(kind, pin)) return false
        if (kind == SayLoPinKind.MAIN) privacy.setAppLock(true)
        return true
    }

    fun lockNow() = privacy.lockNow()

    companion object {
        val LOCK_AFTER_OPTIONS = listOf(0, 60, 300, 1800)
    }
}
