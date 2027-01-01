package io.paritytech.polkadotapp.feature_device_sync_impl.domain.activeInstallation

import io.paritytech.polkadotapp.common.utils.flatMap
import io.paritytech.polkadotapp.feature_device_sync_impl.domain.transfer.DeviceTransferSeedProvider
import io.paritytech.polkadotapp.feature_statement_store_api.data.StatementStoreService
import io.paritytech.polkadotapp.feature_statement_store_api.data.TopicFilter
import io.paritytech.polkadotapp.feature_statement_store_api.domain.NeededIdentityStatements
import javax.inject.Inject

/** The record of the installation in use, which every other installation of the account reads. */
class InstallationIdentityStatements @Inject constructor(
    private val seedProvider: DeviceTransferSeedProvider,
    private val statementStoreService: StatementStoreService,
) : NeededIdentityStatements {
    // There is always a record, so an answer without one cannot be trusted.
    override suspend fun lowestExpiry(): Result<ULong?> {
        return seedProvider.get()
            .flatMap { seed -> statementStoreService.fetchStatements(TopicFilter.MatchAll(listOf(seed.activeDeviceTopic.value))) }
            .mapCatching { records -> records.minOf { it.body.expiry } }
    }
}
