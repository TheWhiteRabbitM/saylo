package io.paritytech.polkadotapp.feature_settings_impl.domain.settings

import io.paritytech.polkadotapp.common.domain.privacy.SayLoPrivacy
import io.paritytech.polkadotapp.common.domain.privacy.SayLoSessionMode
import io.paritytech.polkadotapp.feature_backup_api.domain.WalletBackupStatus
import io.paritytech.polkadotapp.feature_backup_api.domain.WalletBackupStatusService
import io.paritytech.polkadotapp.feature_chats_api.domain.BlockedContactsRepository
import io.paritytech.polkadotapp.feature_coinage_api.domain.model.CoinageAccountBackupStatus
import io.paritytech.polkadotapp.feature_coinage_api.domain.recycling.CoinageRecyclingStrategySettings
import io.paritytech.polkadotapp.feature_coinage_api.domain.recycling.RecyclingStrategyType
import io.paritytech.polkadotapp.feature_coinage_api.domain.service.CoinageAccountBackupObserver
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import javax.inject.Inject

class SettingsInteractor @Inject constructor(
    private val walletBackupStatusService: WalletBackupStatusService,
    private val blockedContactsRepository: BlockedContactsRepository,
    private val recyclingStrategySettings: CoinageRecyclingStrategySettings,
    private val coinageAccountBackupObserver: CoinageAccountBackupObserver,
    private val privacy: SayLoPrivacy,
) {
    /** Under the panic PIN the way to the recovery phrase must not be there. */
    fun observeIsBackupVisible(): Flow<Boolean> = privacy.mode.map { it != SayLoSessionMode.DECOY }

    fun observeBackupStatus(): Flow<Result<WalletBackupStatus>> = walletBackupStatusService.observeStatus()

    fun subscribeHasBlockedContacts(): Flow<Boolean> = privacy.unlessDecoy(blockedContactsRepository.subscribeHasBlockedContacts(), decoy = false)

    fun observePrivacyMode(): Flow<RecyclingStrategyType> = recyclingStrategySettings.strategyFlow()

    fun observePaymentsBackupStatus(): Flow<CoinageAccountBackupStatus?> = coinageAccountBackupObserver.subscribeStatus().onStart<CoinageAccountBackupStatus?> { emit(null) }

    suspend fun setPrivacyMode(mode: RecyclingStrategyType): Result<Unit> =
        recyclingStrategySettings.setStrategy(mode)
}
