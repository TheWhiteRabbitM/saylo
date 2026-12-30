package io.paritytech.polkadotapp.feature_settings_impl.domain

import io.paritytech.polkadotapp.common.domain.privacy.SayLoPrivacy
import io.paritytech.polkadotapp.common.domain.privacy.SayLoSessionMode
import javax.inject.Inject
import javax.inject.Singleton

/** Whether the person holding the phone has just proved to be its owner. The phrase is not read without it. */
@Singleton
class RecoveryPhraseAccess @Inject constructor(private val privacy: SayLoPrivacy) {
    @Volatile
    private var isGranted = false

    fun grant() {
        isGranted = true
    }

    fun revoke() {
        isGranted = false
    }

    fun isOpen(): Boolean = isGranted && (privacy.mode.value == SayLoSessionMode.NORMAL || privacy.mode.value == SayLoSessionMode.REVEALED)
}
