package io.paritytech.polkadotapp.feature_statement_store_api.domain

/** What one feature still needs of the statements signed by our identity account, which share one small allowance. */
interface NeededIdentityStatements {
    /** Nothing this feature signed with a lower expiry is needed any more. Null when it needs none at all. */
    suspend fun lowestExpiry(): Result<ULong?>
}
