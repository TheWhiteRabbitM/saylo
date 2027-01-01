package io.paritytech.polkadotapp.feature_dotns_gateway_impl.data.repository

import io.paritytech.polkadotapp.chains.di.RemoteSourceQualifier
import io.paritytech.polkadotapp.chains.multiNetwork.KnownChains
import io.paritytech.polkadotapp.chains.storage.source.StorageDataSource
import io.paritytech.polkadotapp.chains.storage.source.query.metadata
import io.paritytech.polkadotapp.chains.storage.source.queryCatching
import io.paritytech.polkadotapp.common.domain.model.AccountId
import io.paritytech.polkadotapp.common.utils.mapValuesNotNull
import io.paritytech.polkadotapp.feature_dotns_gateway_api.domain.model.DotNsAccountNames
import io.paritytech.polkadotapp.feature_dotns_gateway_impl.data.api.consumers
import io.paritytech.polkadotapp.feature_dotns_gateway_impl.data.api.consumersWithUsernames
import io.paritytech.polkadotapp.feature_dotns_gateway_impl.data.model.toDomain
import javax.inject.Inject

/**
 * Usernames kept on the People chain. Some registered people, those who paid the fee among them, are
 * listed there and not in `DotnsGateway.AccountNames`.
 */
interface ConsumerNamesDataSource {
    suspend fun getNames(accountIds: Collection<AccountId>): Result<Map<AccountId, DotNsAccountNames>>

    suspend fun getAllNames(): Result<Map<AccountId, DotNsAccountNames>>
}

class RealConsumerNamesDataSource @Inject constructor(
    @param:RemoteSourceQualifier private val remoteStorageSource: StorageDataSource,
    private val knownChains: KnownChains,
) : ConsumerNamesDataSource {
    override suspend fun getNames(accountIds: Collection<AccountId>): Result<Map<AccountId, DotNsAccountNames>> {
        if (accountIds.isEmpty()) return Result.success(emptyMap())

        return remoteStorageSource.queryCatching(knownChains.people) {
            metadata.consumersWithUsernames?.consumers?.entries(accountIds).orEmpty()
                .mapValuesNotNull { (_, record) -> record.toDomain() }
        }
    }

    override suspend fun getAllNames(): Result<Map<AccountId, DotNsAccountNames>> {
        return remoteStorageSource.queryCatching(knownChains.people) {
            metadata.consumersWithUsernames?.consumers?.entries().orEmpty()
                .mapValuesNotNull { (_, record) -> record.toDomain() }
        }
    }
}
