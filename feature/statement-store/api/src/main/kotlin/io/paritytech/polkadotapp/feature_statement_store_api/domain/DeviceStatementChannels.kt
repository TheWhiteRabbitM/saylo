package io.paritytech.polkadotapp.feature_statement_store_api.domain

import io.paritytech.polkadotapp.feature_statement_store_api.data.StatementChannel

/** Where a session puts its requests and its responses. A channel holds one statement, and a newer one replaces it. */
class OutgoingChannels(val request: StatementChannel, val response: StatementChannel)

/**
 * Channels that a newly linked device takes over from one that is no longer linked. Statements never leave our account
 * by themselves, so channels of its own would leave every device we ever linked there.
 */
interface DeviceStatementChannels {
    enum class Session { SIGN_IN, SYNC }

    /** Null for a device that has channels of its own. */
    suspend fun channelsFor(deviceSessionId: String, session: Session): OutgoingChannels?
}
