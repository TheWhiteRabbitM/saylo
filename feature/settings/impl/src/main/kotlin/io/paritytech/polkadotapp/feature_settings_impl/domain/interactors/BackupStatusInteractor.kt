package io.paritytech.polkadotapp.feature_settings_impl.domain.interactors

import io.paritytech.polkadotapp.common.domain.privacy.SayLoPinKind
import io.paritytech.polkadotapp.feature_settings_impl.domain.RecoveryPhraseAccess
import io.paritytech.polkadotapp.common.domain.privacy.SayLoPrivacy
import io.paritytech.polkadotapp.common.domain.privacy.SayLoSessionMode
import io.paritytech.polkadotapp.feature_backup_api.domain.ExistingPasskeyVerificationMethod
import io.paritytech.polkadotapp.feature_backup_api.domain.WalletBackupStatus
import io.paritytech.polkadotapp.feature_backup_api.domain.WalletBackupStatusService
import io.paritytech.polkadotapp.tools_authentication_api.domain.BiometricsService
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

interface BackupStatusInteractor {
    fun observeStatus(): Flow<Result<WalletBackupStatus>>

    suspend fun passkeyVerificationMethod(): ExistingPasskeyVerificationMethod

    suspend fun checkPasskeyOnRequest(): Result<Boolean>

    suspend fun performOneTimeAuthentication(): Result<Unit>

    /** SayLo's own PIN, when there is one, is asked instead of the phone's: other people may know that. */
    fun asksOwnPin(): Boolean

    fun confirmOwnPin(pin: String): Boolean

    /** Fails after the panic PIN, which is accepted like the others so that nobody sees the difference. */
    fun phraseAccess(): Result<Unit>
}

class RealBackupStatusInteractor @Inject constructor(
    private val walletBackupStatusService: WalletBackupStatusService,
    private val biometricsService: BiometricsService,
    private val privacy: SayLoPrivacy,
    private val phraseAccess: RecoveryPhraseAccess,
) : BackupStatusInteractor {
    override fun observeStatus(): Flow<Result<WalletBackupStatus>> = walletBackupStatusService.observeStatus()

    override suspend fun passkeyVerificationMethod(): ExistingPasskeyVerificationMethod =
        walletBackupStatusService.passkeyVerificationMethod()

    override suspend fun checkPasskeyOnRequest(): Result<Boolean> = walletBackupStatusService.checkPasskey()

    override suspend fun performOneTimeAuthentication(): Result<Unit> {
        // Whoever forced the phone open can also ask for its PIN, which this prompt accepts.
        if (privacy.mode.value == SayLoSessionMode.DECOY) return Result.failure(IllegalStateException("Opened with the panic PIN"))

        if (asksOwnPin()) return Result.failure(IllegalStateException("SayLo's own PIN is needed"))

        return biometricsService.performOneTimeAuthentication().onSuccess { phraseAccess.grant() }
    }

    override fun asksOwnPin(): Boolean = privacy.hasOwnLock()

    override fun confirmOwnPin(pin: String): Boolean {
        if (privacy.mode.value == SayLoSessionMode.DECOY) return privacy.confirmPin(pin, setOf(SayLoPinKind.PANIC)) != null

        val isRight = privacy.confirmPin(pin, setOf(SayLoPinKind.MAIN, SayLoPinKind.HIDDEN)) != null
        if (isRight) phraseAccess.grant()
        return isRight
    }

    override fun phraseAccess(): Result<Unit> =
        if (phraseAccess.isOpen()) Result.success(Unit) else Result.failure(IllegalStateException("The phrase stays closed"))
}
