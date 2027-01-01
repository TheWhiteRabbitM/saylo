package io.paritytech.polkadotapp.feature_transaction_storage_api.domain

import io.paritytech.polkadotapp.feature_transactions.api.domain.model.TransactionOrigin

interface TransactionStorageService {
    /**
     * Submits [data] as a transaction-storage `store` extrinsic on the Bulletin chain
     * signed by [origin]. Returns the blake2b-256 hash of [data] as a 0x-prefixed hex string.
     */
    suspend fun store(data: ByteArray, origin: TransactionOrigin): Result<String>

    /**
     * Makes [data], which is already stored, last one more period after the current one. It is charged at once to the
     * authorization of [origin], on a counter of its own, and it cannot be undone.
     */
    suspend fun renew(data: ByteArray, origin: TransactionOrigin): Result<Unit>
}
