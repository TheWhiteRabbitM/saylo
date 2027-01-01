package io.paritytech.polkadotapp.feature_statement_store_impl.domain.slotAllocator

import io.paritytech.polkadotapp.chains.multiNetwork.KnownChains
import io.paritytech.polkadotapp.chains.multiNetwork.connection.ChainConnectionRefCounter
import io.paritytech.polkadotapp.chains.multiNetwork.connection.withConnectionEnabled
import io.paritytech.polkadotapp.common.domain.model.AccountId
import io.paritytech.polkadotapp.common.utils.CoroutineDispatchers
import io.paritytech.polkadotapp.common.utils.flatMap
import io.paritytech.polkadotapp.common.utils.logFailure
import io.paritytech.polkadotapp.common.utils.runCancellableCatching
import io.paritytech.polkadotapp.feature_statement_store_impl.data.repository.StatementStoreSlotAllocationRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

private const val CONNECTION_LABEL = "StatementStoreSlotBackgroundRenewal"

/**
 * Renews every slot of the previous period, one at a time and apart. This takes minutes, so the lock is free between
 * two of them: who needs a slot right away does not wait for the others.
 */
@Singleton
class StatementStoreSlotBackgroundRenewal @Inject constructor(
    private val renewer: StatementStoreSlotRenewer,
    private val contextResolver: AllocateContextResolver,
    private val renewalLock: StatementStoreSlotRenewalLock,
    private val pace: StatementStoreSlotRenewalPace,
    private val allocationRepository: StatementStoreSlotAllocationRepository,
    private val currentPeriodProvider: CurrentPeriodProvider,
    private val chainConnectionRefCounter: ChainConnectionRefCounter,
    private val knownChains: KnownChains,
    dispatchers: CoroutineDispatchers,
) : CoroutineScope {
    override val coroutineContext = dispatchers.io + SupervisorJob()

    private var running: Deferred<Result<Unit>>? = null
    private val turns = MutableStateFlow(0)

    /** Starts the renewal, or returns the one that is already going. */
    @Synchronized
    fun start(): Deferred<Result<Unit>> {
        return running?.takeIf { it.isActive } ?: async { renewAll() }.also { running = it }
    }

    /** Returns when [target] has no slot left to renew, which may be at once. */
    suspend fun awaitRenewed(target: AccountId): Result<Unit> = runCancellableCatching {
        if (isStale(target)) {
            val renewal = start()
            val isRenewed = turns.filter { !isStale(target) }.map { Result.success(Unit) }
            val isOver = flow { emit(renewal.await()) }.map { outcome -> if (isStale(target)) outcome.orNotRenewed() else Result.success(Unit) }

            merge(isRenewed, isOver).first()
        } else {
            Result.success(Unit)
        }
    }.flatMap { it }

    private suspend fun renewAll(): Result<Unit> = runCancellableCatching {
        chainConnectionRefCounter.withConnectionEnabled(knownChains.people, CONNECTION_LABEL) { renewOneByOne() }
    }
        .flatMap { it }
        .logFailure("Failed to renew slots in background")

    private suspend fun renewOneByOne(): Result<Unit> {
        val notSent = mutableMapOf<Long, Throwable>()

        while (true) {
            pace.awaitTurn()

            val turn = renewalLock.withLock { contextResolver.resolve().flatMap { renewer.renewNext(it, except = notSent.keys) } }
                .getOrElse { return Result.failure(it) }

            when (turn) {
                RenewalTurn.Done -> return notSent.values.firstOrNull()?.let { Result.failure(it) } ?: Result.success(Unit)
                is RenewalTurn.NotSent -> notSent[turn.id] = turn.error
                RenewalTurn.Sent -> Unit
            }
            turns.update { it + 1 }
        }
    }

    private suspend fun isStale(target: AccountId): Boolean {
        return allocationRepository.staleRows(knownChains.people, currentPeriodProvider.current()).any { it.accountId == target }
    }

    private fun Result<Unit>.orNotRenewed(): Result<Unit> = flatMap { Result.failure(IllegalStateException("The slot was not renewed")) }
}
