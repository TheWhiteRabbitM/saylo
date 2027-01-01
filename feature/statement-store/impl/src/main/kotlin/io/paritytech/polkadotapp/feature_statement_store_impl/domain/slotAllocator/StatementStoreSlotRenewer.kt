package io.paritytech.polkadotapp.feature_statement_store_impl.domain.slotAllocator

import io.paritytech.polkadotapp.common.domain.model.AccountId

interface StatementStoreSlotRenewer {
    /**
     * Full sync: every stale row for the current `(chain, collection)` is considered.
     * Rows are sorted `(priority.level DESC, accountId == priorityAccount ? 0 : 1,
     * sinceMillis DESC)` and paired with free seqs in that order. Rows that exceed
     * the free-seq pool are deleted unconditionally. The chain capacity is the truth.
     *
     * This takes minutes. It is for a [priorityAccount] that needs a new seq when there are not
     * enough for everybody: one can be taken from somebody only after it is known who keeps theirs.
     */
    suspend fun renew(context: AllocateContext, priorityAccount: AccountId? = null): Result<Unit>

    /** Renews only the stale row of [account]. Does nothing when there is none, or when rows with a higher priority need every free seq. */
    suspend fun renewFor(context: AllocateContext, account: AccountId): Result<Unit>

    /**
     * Renews one stale row, picked at random among those that fit, so that their order says nothing.
     * Rows that do not fit are deleted at the end, as in [renew].
     *
     * @param except the rows that could not be sent, to leave for another time
     */
    suspend fun renewNext(context: AllocateContext, except: Set<Long>): Result<RenewalTurn>
}

sealed interface RenewalTurn {
    data object Done : RenewalTurn

    data object Sent : RenewalTurn

    data class NotSent(val id: Long, val error: Throwable) : RenewalTurn
}
