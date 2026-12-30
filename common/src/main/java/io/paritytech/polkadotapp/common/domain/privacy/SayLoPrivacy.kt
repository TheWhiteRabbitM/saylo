package io.paritytech.polkadotapp.common.domain.privacy

import android.annotation.SuppressLint
import android.content.Context
import android.os.SystemClock
import android.util.Base64
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.inject.Inject
import javax.inject.Singleton

data class SayLoPrivacySettings(
    val screenShield: Boolean,
    val incognitoKeyboard: Boolean,
    val appLock: Boolean,
    val lockAfterSeconds: Int,
    val biometricUnlock: Boolean,
    val hasPin: Boolean,
    val hasHiddenPin: Boolean,
    val hasPanicPin: Boolean,
    val instantNotifications: Boolean,
    val announceSayLo: Boolean,
    val checkUpdates: Boolean,
)

/** What the current unlocked session may show. */
enum class SayLoSessionMode {
    /** The lock screen covers the app. */
    LOCKED,

    /** Everything except hidden chats. */
    NORMAL,

    /** Everything, hidden chats included (opened with the hidden-chats PIN). */
    REVEALED,

    /** Opened with the panic PIN: the app looks freshly installed, no chat is shown. */
    DECOY,
}

enum class SayLoPinKind(val key: String) { MAIN("pin_main"), HIDDEN("pin_hidden"), PANIC("pin_panic") }

/**
 * SayLo privacy switches, PINs (salted PBKDF2, never stored in clear), the per-session visibility mode
 * and the set of hidden chats. Chat keys are the hex form of the chat id.
 */
@Singleton
class SayLoPrivacy @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val prefs = context.getSharedPreferences("saylo_privacy", Context.MODE_PRIVATE)

    private val settingsState = MutableStateFlow(readSettings())
    private val modeState = MutableStateFlow(if (settingsState.value.appLock && settingsState.value.hasPin) SayLoSessionMode.LOCKED else SayLoSessionMode.NORMAL)
    private val hiddenState = MutableStateFlow(prefs.getStringSet(KEY_HIDDEN, emptySet())!!.toSet())
    private val pinAttempts = SayLoPinAttempts(
        now = SystemClock::elapsedRealtime,
        loadFailures = { prefs.getInt(KEY_PIN_FAILURES, 0) },
        saveFailures = ::savePinFailures,
    )

    @Volatile
    private var backgroundedAt: Long? = null

    // What was changed after opening with the panic PIN: it looks done, and nothing real moves.
    private val decoyState = MutableStateFlow<SayLoPrivacySettings?>(null)

    val settings: StateFlow<SayLoPrivacySettings> = settingsState.asStateFlow()

    /** [settings] as the lock's own screen may show them. */
    val shownSettings: Flow<SayLoPrivacySettings> = combine(settingsState, modeState, decoyState) { _, _, _ -> currentShownSettings() }
    val mode: StateFlow<SayLoSessionMode> = modeState.asStateFlow()
    val hiddenChats: StateFlow<Set<String>> = hiddenState.asStateFlow()

    fun isChatVisible(chatKey: String, mode: SayLoSessionMode = modeState.value, hidden: Set<String> = hiddenState.value): Boolean {
        return when (mode) {
            SayLoSessionMode.NORMAL -> chatKey !in hidden
            SayLoSessionMode.REVEALED -> true
            SayLoSessionMode.LOCKED, SayLoSessionMode.DECOY -> false
        }
    }

    /** [real] in every session but the panic one, which gets [decoy]. */
    fun <T> unlessDecoy(real: Flow<T>, decoy: T): Flow<T> = combine(real, modeState) { value, mode ->
        if (mode == SayLoSessionMode.DECOY) decoy else value
    }

    /** Notifications must not reveal the sender or text of hidden chats, nor anything while the decoy is open. */
    fun shouldMaskNotification(chatKey: String): Boolean {
        return chatKey in hiddenState.value || modeState.value == SayLoSessionMode.DECOY
    }

    fun currentShownSettings(): SayLoPrivacySettings {
        val real = settingsState.value
        if (modeState.value != SayLoSessionMode.DECOY) return real

        return decoyState.value ?: real.copy(hasHiddenPin = false, hasPanicPin = false)
    }

    fun changeDecoySettings(change: (SayLoPrivacySettings) -> SayLoPrivacySettings) {
        if (modeState.value == SayLoSessionMode.DECOY) decoyState.value = change(currentShownSettings())
    }

    fun setHidden(chatKey: String, hidden: Boolean) {
        hiddenState.update { if (hidden) it + chatKey else it - chatKey }
        prefs.edit().putStringSet(KEY_HIDDEN, hiddenState.value).apply()
    }

    fun setScreenShield(enabled: Boolean) = putBoolean(KEY_SCREEN_SHIELD, enabled)

    fun setIncognitoKeyboard(enabled: Boolean) = putBoolean(KEY_INCOGNITO_KEYBOARD, enabled)

    fun setInstantNotifications(enabled: Boolean) = putBoolean(KEY_INSTANT_NOTIFICATIONS, enabled)

    fun setAnnounceSayLo(enabled: Boolean) = putBoolean(KEY_ANNOUNCE_SAYLO, enabled)

    fun setCheckUpdates(enabled: Boolean) = putBoolean(KEY_CHECK_UPDATES, enabled)

    fun setBiometricUnlock(enabled: Boolean) = putBoolean(KEY_BIOMETRIC, enabled)

    fun setLockAfterSeconds(seconds: Int) {
        prefs.edit().putInt(KEY_LOCK_AFTER, seconds).apply()
        settingsState.value = readSettings()
    }

    /** App lock needs a main PIN; turning it off also clears the hidden-chats and panic PINs that rely on it. */
    fun setAppLock(enabled: Boolean) {
        if (enabled && !settingsState.value.hasPin) return
        val editor = prefs.edit().putBoolean(KEY_APP_LOCK, enabled)
        if (!enabled) {
            SayLoPinKind.entries.forEach { editor.remove(it.key) }
            // Without the hidden-chats PIN nothing can reveal them again, so they return to the list.
            editor.putStringSet(KEY_HIDDEN, emptySet())
            hiddenState.value = emptySet()
        }
        editor.apply()
        settingsState.value = readSettings()
        if (!enabled) modeState.value = SayLoSessionMode.NORMAL
    }

    /** Returns false when [pin] is already used by another kind, so each PIN opens exactly one mode. That counts as a wrong PIN. */
    fun setPin(kind: SayLoPinKind, pin: String?): Boolean {
        if (pin == null) {
            val editor = prefs.edit().remove(kind.key)
            if (kind == SayLoPinKind.HIDDEN) {
                editor.putStringSet(KEY_HIDDEN, emptySet())
                hiddenState.value = emptySet()
            }
            editor.apply()
            settingsState.value = readSettings()
            return true
        }
        if (pinAttempts.waitMillis() > 0) return false
        val clash = SayLoPinKind.entries.any { it != kind && matches(it, pin) }
        if (clash) {
            pinAttempts.attempt { null }
            return false
        }

        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val value = encode(salt) + ":" + encode(hash(pin, salt))
        prefs.edit().putString(kind.key, value).apply()
        settingsState.value = readSettings()
        return true
    }

    fun unlockWithPin(pin: String): Boolean {
        val kind = pinAttempts.attempt { kindOf(pin) } ?: return false
        modeState.value = when (kind) {
            SayLoPinKind.MAIN -> SayLoSessionMode.NORMAL
            SayLoPinKind.HIDDEN -> SayLoSessionMode.REVEALED
            SayLoPinKind.PANIC -> SayLoSessionMode.DECOY
        }
        return true
    }

    /** Checks one of the [accepted] PINs without changing what the app shows. */
    fun confirmPin(pin: String, accepted: Set<SayLoPinKind>): SayLoPinKind? = pinAttempts.attempt { kindOf(pin)?.takeIf { it in accepted } }

    /** Whether SayLo has a PIN of its own to ask before showing or saving what matters most. */
    fun hasOwnLock(): Boolean = settingsState.value.appLock && settingsState.value.hasPin

    /** How long PINs are refused after too many wrong ones, 0 when they are not. */
    fun pinWaitMillis(): Long = pinAttempts.waitMillis()

    fun unlockWithBiometrics() {
        modeState.value = SayLoSessionMode.NORMAL
    }

    fun lockNow() {
        if (settingsState.value.appLock && settingsState.value.hasPin) {
            modeState.value = SayLoSessionMode.LOCKED
        } else {
            modeState.value = SayLoSessionMode.NORMAL
        }
    }

    /**
     * Whether another app may still use SayLo without a new unlock. The mode changes only when SayLo comes back on
     * screen, so the time in the background counts here too. Never below [OTHER_APPS_GRACE_SECONDS]: unlocking for
     * the other app and going back to it takes a moment.
     */
    fun isOpenForOtherApps(): Boolean {
        val settings = settingsState.value
        val since = backgroundedAt
        val graceSeconds = maxOf(settings.lockAfterSeconds, OTHER_APPS_GRACE_SECONDS)
        val expired = settings.appLock && settings.hasPin && since != null && SystemClock.elapsedRealtime() - since >= graceSeconds * 1000L

        return !expired && (modeState.value == SayLoSessionMode.NORMAL || modeState.value == SayLoSessionMode.REVEALED)
    }

    fun onAppBackgrounded() {
        backgroundedAt = SystemClock.elapsedRealtime()
    }

    fun onAppForegrounded() {
        val since = backgroundedAt ?: return
        backgroundedAt = null
        val settings = currentShownSettings()
        if (!settings.appLock || !settings.hasPin) return
        if (SystemClock.elapsedRealtime() - since >= settings.lockAfterSeconds * 1000L) {
            modeState.value = SayLoSessionMode.LOCKED
        }
    }

    private fun kindOf(pin: String): SayLoPinKind? = SayLoPinKind.entries.firstOrNull { matches(it, pin) }

    // Written at once: a wrong PIN must count even when the app is killed right after it.
    @SuppressLint("ApplySharedPref")
    private fun savePinFailures(failures: Int) {
        prefs.edit().putInt(KEY_PIN_FAILURES, failures).commit()
    }

    private fun matches(kind: SayLoPinKind, pin: String): Boolean {
        val stored = prefs.getString(kind.key, null) ?: return false
        val parts = stored.split(":")
        if (parts.size != 2) return false
        val salt = decode(parts[0])
        return MessageDigest.isEqual(hash(pin, salt), decode(parts[1]))
    }

    private fun hash(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, PBKDF2_ITERATIONS, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    private fun putBoolean(key: String, value: Boolean) {
        prefs.edit().putBoolean(key, value).apply()
        settingsState.value = readSettings()
    }

    private fun readSettings() = SayLoPrivacySettings(
        screenShield = prefs.getBoolean(KEY_SCREEN_SHIELD, true),
        incognitoKeyboard = prefs.getBoolean(KEY_INCOGNITO_KEYBOARD, true),
        appLock = prefs.getBoolean(KEY_APP_LOCK, false),
        lockAfterSeconds = prefs.getInt(KEY_LOCK_AFTER, 60),
        biometricUnlock = prefs.getBoolean(KEY_BIOMETRIC, false),
        hasPin = prefs.contains(SayLoPinKind.MAIN.key),
        hasHiddenPin = prefs.contains(SayLoPinKind.HIDDEN.key),
        hasPanicPin = prefs.contains(SayLoPinKind.PANIC.key),
        instantNotifications = prefs.getBoolean(KEY_INSTANT_NOTIFICATIONS, false),
        announceSayLo = prefs.getBoolean(KEY_ANNOUNCE_SAYLO, true),
        checkUpdates = prefs.getBoolean(KEY_CHECK_UPDATES, true),
    )

    private fun encode(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)

    private fun decode(value: String) = Base64.decode(value, Base64.NO_WRAP)

    private companion object {
        const val OTHER_APPS_GRACE_SECONDS = 60
        const val PBKDF2_ITERATIONS = 60_000
        const val KEY_SCREEN_SHIELD = "screen_shield"
        const val KEY_INCOGNITO_KEYBOARD = "incognito_keyboard"
        const val KEY_APP_LOCK = "app_lock"
        const val KEY_LOCK_AFTER = "lock_after"
        const val KEY_BIOMETRIC = "biometric_unlock"
        const val KEY_INSTANT_NOTIFICATIONS = "instant_notifications"
        const val KEY_ANNOUNCE_SAYLO = "announce_saylo"
        const val KEY_CHECK_UPDATES = "check_updates"
        const val KEY_PIN_FAILURES = "pin_failures"
        const val KEY_HIDDEN = "hidden_chats"
    }
}
