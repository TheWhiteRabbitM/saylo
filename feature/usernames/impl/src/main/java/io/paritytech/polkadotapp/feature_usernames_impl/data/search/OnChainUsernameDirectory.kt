package io.paritytech.polkadotapp.feature_usernames_impl.data.search

import io.paritytech.polkadotapp.common.domain.model.AccountId
import io.paritytech.polkadotapp.feature_dotns_gateway_api.data.repository.DotNsGatewayRepository
import io.paritytech.polkadotapp.feature_dotns_gateway_api.domain.model.DotNsAccountNames
import io.paritytech.polkadotapp.feature_usernames_api.domain.model.FoundUser
import io.paritytech.polkadotapp.feature_usernames_api.domain.model.Username
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * SayLo: username search without the Parity identity backend. The whole `DotnsGateway.AccountNames` map
 * (a few thousand entries) is read from Asset Hub and filtered on the device.
 */
@Singleton
class OnChainUsernameDirectory @Inject constructor(
    private val dotNsGatewayRepository: DotNsGatewayRepository,
) {
    private class Entry(val accountId: AccountId, val label: String)

    private val mutex = Mutex()
    private var entries: List<Entry>? = null
    private var loadedAtMillis = 0L

    suspend fun search(query: String): Result<List<FoundUser>> {
        val normalized = query.trim().removePrefix("@").lowercase()
        if (normalized.isEmpty()) return Result.success(emptyList())

        return loadEntries().map { all ->
            all.filter { it.label.startsWith(normalized) }
                .sortedWith(compareBy({ it.label.length }, { it.label }))
                .take(MAX_RESULTS)
                .map { FoundUser(accountId = it.accountId, username = Username.fromFullValue(it.label), onChainData = null) }
        }
    }

    private suspend fun loadEntries(): Result<List<Entry>> = mutex.withLock {
        val cached = entries
        val now = System.currentTimeMillis()
        if (cached != null && now - loadedAtMillis < TTL_MILLIS) return@withLock Result.success(cached)

        val fresh = dotNsGatewayRepository.getAllAccountNames()
            .map { names -> names.flatMap { (accountId, record) -> record.toEntries(accountId) } }
            .onSuccess {
                entries = it
                loadedAtMillis = now
            }

        // A failed refresh keeps serving the previous snapshot when there is one.
        if (fresh.isFailure && cached != null) Result.success(cached) else fresh
    }

    private fun DotNsAccountNames.toEntries(accountId: AccountId): List<Entry> {
        return listOfNotNull(liteLabel, fullLabel)
            .distinct()
            .map { Entry(accountId, it.lowercase()) }
    }

    private companion object {
        const val TTL_MILLIS = 5 * 60 * 1000L
        const val MAX_RESULTS = 30
    }
}
