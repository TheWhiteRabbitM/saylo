package io.paritytech.polkadotapp.chains.multiNetwork.connection

import io.paritytech.polkadotapp.chains.multiNetwork.chain.model.ChainId
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

private val SUBSCRIPTION_HOLD_LIMIT = 1.minutes

interface ChainConnectionRefCounter {
    fun shouldConnectionBeEnabled(chainId: ChainId): Flow<Boolean>

    suspend fun requestConnectionEnabled(chainIds: Set<ChainId>, label: String): EnabledChainConnectionReference
}

suspend fun ChainConnectionRefCounter.requestConnectionEnabled(chainId: ChainId, label: String): EnabledChainConnectionReference {
    return requestConnectionEnabled(setOf(chainId), label)
}

suspend fun <R> ChainConnectionRefCounter.withConnectionEnabled(
    chainIds: Set<ChainId>,
    label: String,
    block: suspend () -> R
): R {
    val ref = requestConnectionEnabled(chainIds, label)
    return try {
        block()
    } finally {
        ref.release()
    }
}

suspend fun <R> ChainConnectionRefCounter.withConnectionEnabled(
    chainId: ChainId,
    label: String,
    block: suspend () -> R
): R {
    return withConnectionEnabled(setOf(chainId), label, block)
}

/**
 * Keeps [chainId] connected while the returned flow gets its first answers. After [limit] only the app being on
 * screen, or work that asked for the connection, keeps it: a screen left open would otherwise hold every chain
 * for as long as the process lives.
 */
fun <T> Flow<T>.holdingConnection(
    refCounter: ChainConnectionRefCounter,
    chainId: ChainId,
    label: String,
    limit: Duration = SUBSCRIPTION_HOLD_LIMIT,
): Flow<T> = flow {
    coroutineScope {
        val hold = launch(start = CoroutineStart.UNDISPATCHED) {
            withTimeoutOrNull(limit) {
                refCounter.withConnectionEnabled(chainId, label) { awaitCancellation() }
            }
        }
        emitAll(this@holdingConnection)
        hold.cancel()
    }
}

interface EnabledChainConnectionReference {
    suspend fun release()
}

@Singleton
class RealChainConnectionRefCounter @Inject constructor() : ChainConnectionRefCounter {
    private val mutex = Mutex()

    // Read outside the mutex by shouldConnectionBeEnabled, so a plain map could hand two callers different counters
    private val refCounts = ConcurrentHashMap<ChainId, MutableStateFlow<Int>>()

    override fun shouldConnectionBeEnabled(chainId: ChainId): Flow<Boolean> {
        return getOrCreateRefCountFlow(chainId)
            .map { it > 0 }
            .distinctUntilChanged()
    }

    override suspend fun requestConnectionEnabled(
        chainIds: Set<ChainId>,
        label: String
    ): EnabledChainConnectionReference {
        mutex.withLock {
            chainIds.forEach { chainId ->
                val flow = getOrCreateRefCountFlow(chainId)
                val newCount = flow.value + 1
                flow.value = newCount
                Timber.d("Requested connection for $chainId by '$label', refCount=$newCount")
            }
        }

        return RealEnabledChainConnectionReference(chainIds, label)
    }

    private fun getOrCreateRefCountFlow(chainId: ChainId): MutableStateFlow<Int> {
        return refCounts.getOrPut(chainId) { MutableStateFlow(0) }
    }

    private inner class RealEnabledChainConnectionReference(
        private val chainIds: Set<ChainId>,
        private val label: String
    ) : EnabledChainConnectionReference {
        private var released = false

        override suspend fun release() {
            withContext(NonCancellable) {
                mutex.withLock {
                    check(!released) { "Reference '$label' for chains $chainIds has already been released" }
                    released = true

                    chainIds.forEach { chainId ->
                        val flow = refCounts[chainId] ?: return@forEach
                        val newCount = (flow.value - 1).coerceAtLeast(0)
                        flow.value = newCount
                        Timber.d("Released connection for $chainId by '$label', refCount=$newCount")
                    }
                }
            }
        }
    }
}
