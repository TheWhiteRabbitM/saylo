@file:OptIn(ExperimentalTime::class)

package io.paritytech.polkadotapp.feature_statement_store_impl.domain.slotAllocator

import kotlin.random.asKotlinRandom
import java.security.SecureRandom
import io.paritytech.polkadotapp.chains.extrinsic.ExtrinsicStatus
import io.paritytech.polkadotapp.common.domain.model.AccountId
import io.paritytech.polkadotapp.common.domain.model.CurrentTimeContext
import io.paritytech.polkadotapp.common.utils.coerceToUnit
import io.paritytech.polkadotapp.common.utils.flatMap
import io.paritytech.polkadotapp.feature_chain_resources_api.data.api.resourcesCalls
import io.paritytech.polkadotapp.feature_chain_resources_api.data.api.setStatementStoreAccount
import io.paritytech.polkadotapp.feature_people_api.domain.PeopleCollection
import io.paritytech.polkadotapp.feature_statement_store_api.domain.slotAllocator.freeSlots
import io.paritytech.polkadotapp.feature_statement_store_impl.data.repository.StatementStoreSlotAllocationRecord
import io.paritytech.polkadotapp.feature_statement_store_impl.data.repository.StatementStoreSlotAllocationRepository
import io.paritytech.polkadotapp.feature_statement_store_impl.data.signer.origins.StatementStoreOrigins
import io.paritytech.polkadotapp.feature_transactions.api.data.ExtrinsicService
import timber.log.Timber
import javax.inject.Inject
import kotlin.time.ExperimentalTime

class RealStatementStoreSlotRenewer @Inject constructor(
    private val allocationRepository: StatementStoreSlotAllocationRepository,
    private val slotLoader: StatementStoreSlotLoader,
    private val statementStoreOrigins: StatementStoreOrigins,
    private val extrinsicService: ExtrinsicService,
    private val currentTimeContext: CurrentTimeContext,
    private val pace: StatementStoreSlotRenewalPace,
) : StatementStoreSlotRenewer {
    override suspend fun renew(context: AllocateContext, priorityAccount: AccountId?): Result<Unit> {
        return planRenewal(context, priorityAccount)
            .flatMap { plan ->
                renewPairings(context, plan.pairings)
                    .onSuccess { plan.overflow.forEach { row -> allocationRepository.deleteById(row.id) } }
            }
            .coerceToUnit()
            .onFailure { Timber.e(it, "renewer failed (period=${context.period})") }
    }

    override suspend fun renewFor(context: AllocateContext, account: AccountId): Result<Unit> {
        return planRenewal(context, priorityAccount = account).flatMap { plan ->
            val own = plan.pairings.firstOrNull { it.row.accountId == account }
            if (own != null) renewPairing(context, own) else Result.success(Unit)
        }
    }

    override suspend fun renewNext(context: AllocateContext, except: Set<Long>): Result<RenewalTurn> {
        return planRenewal(context, priorityAccount = null).mapCatching { plan ->
            val next = plan.pairings.filter { it.row.id !in except }.randomOrNull(renewalRandom)
            if (next != null) {
                renewPairing(context, next).fold(onSuccess = { RenewalTurn.Sent }, onFailure = { RenewalTurn.NotSent(next.row.id, it) })
            } else {
                if (except.isEmpty()) plan.overflow.forEach { row -> allocationRepository.deleteById(row.id) }
                RenewalTurn.Done
            }
        }
    }

    private suspend fun planRenewal(context: AllocateContext, priorityAccount: AccountId?): Result<RenewalPlan> {
        val stale = allocationRepository.staleRows(context.chain.id, context.period)
        if (stale.isEmpty()) {
            Timber.i("renewer: no stale rows for period=${context.period}; skipping")
            return Result.success(RenewalPlan(emptyList(), emptyList()))
        }

        return slotLoader.loadSlots(context).mapCatching { slots ->
            val sorted = stale.sortedWith(renewalComparator(priorityAccount))

            // Free seqs pooled across all available collections; a row may migrate into any of
            // them, since renewal re-claims a seq authorized by the target collection's alias.
            val freeSeqs = slots.freeSlots()

            val pairings = sorted.zip(freeSeqs) { row, free ->
                Pairing(row, free.collection, free.slot.seq)
            }
            val overflow = sorted.drop(pairings.size)

            Timber.i(
                """
                renewer: stale=${stale.size}, freeSeqs=${freeSeqs.size},
                renewing=${pairings.size}, overflowDrop=${overflow.size},
                priorityAccount=$priorityAccount
                """.trimIndent()
            )

            RenewalPlan(pairings, overflow)
        }
    }

    // One extrinsic per renewal, in random order and a few seconds apart, so the chain never shows all of a
    // person's chat accounts renewed in the same block. The first pairing (the priority chat) goes out at once.
    // Each outcome is stored before the next one starts: this takes minutes, and a claim forgotten because the
    // process died would be paid for with a second slot.
    private suspend fun renewPairings(context: AllocateContext, pairings: List<Pairing>): Result<Unit> {
        if (pairings.isEmpty()) return Result.success(Unit)

        val order = listOf(0) + (1 until pairings.size).shuffled(renewalRandom)
        var submissionError: Throwable? = null

        order.forEachIndexed { turn, index ->
            if (turn > 0) pace.awaitTurn()
            renewPairing(context, pairings[index]).onFailure { submissionError = it }
        }

        return submissionError?.let { Result.failure(it) } ?: Result.success(Unit)
    }

    private suspend fun renewPairing(context: AllocateContext, pairing: Pairing): Result<Unit> {
        return submit(context, pairing)
            .mapCatching { inclusion -> storeOutcome(context, pairing, inclusion) }
            .onFailure { error ->
                // Never reached the chain (e.g. no network): the row stays stale and the next run retries it.
                Timber.w(error, "renewer: could not submit row=${pairing.row.id}; keeping it")
            }
    }

    /** The outer result is about sending the extrinsic, the inner one about its execution on chain. */
    private suspend fun submit(context: AllocateContext, pairing: Pairing): Result<Result<ExtrinsicStatus.InBlock>> {
        return extrinsicService.submitExtrinsicsAndAwaitInBlock(context.chain) {
            val origin = statementStoreOrigins.asResourcesStatementStoreSlot(
                period = context.period,
                seq = pairing.seq,
                collection = pairing.collection,
            ).getOrThrow()
            extrinsic(origin = origin) {
                resourcesCalls.setStatementStoreAccount(context.period, pairing.seq, pairing.row.accountId)
            }
        }
            .also { pace.onSubmitted() }
            .mapCatching { perExtrinsic -> perExtrinsic.single() }
    }

    private suspend fun storeOutcome(context: AllocateContext, pairing: Pairing, inclusion: Result<ExtrinsicStatus.InBlock>) {
        if (inclusion.isSuccess) {
            allocationRepository.markRenewed(
                id = pairing.row.id,
                period = context.period,
                since = currentTimeContext.currentTime(),
                newSeq = pairing.seq,
                newCollection = pairing.collection,
            )
        } else {
            Timber.w(inclusion.exceptionOrNull(), "renewer: extrinsic failed for row=${pairing.row.id}; deleting")
            allocationRepository.deleteById(pairing.row.id)
        }
    }
}

private val renewalRandom = SecureRandom().asKotlinRandom()

private class Pairing(
    val row: StatementStoreSlotAllocationRecord,
    val collection: PeopleCollection,
    val seq: UInt,
)

private class RenewalPlan(
    val pairings: List<Pairing>,
    val overflow: List<StatementStoreSlotAllocationRecord>,
)

internal fun renewalComparator(priorityAccount: AccountId?): Comparator<StatementStoreSlotAllocationRecord> {
    return compareByDescending<StatementStoreSlotAllocationRecord> { it.priority.level }
        .thenBy { record -> if (priorityAccount != null && record.accountId == priorityAccount) 0 else 1 }
        .thenByDescending { it.since }
}
