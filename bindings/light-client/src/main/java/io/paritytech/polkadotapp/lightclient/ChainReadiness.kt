package io.paritytech.polkadotapp.lightclient

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import uniffi.truapi_provider.ChainLifecycle
import uniffi.truapi_provider.ChainPhase
import kotlin.time.Duration.Companion.seconds

private val MESSAGE_PEERS_LIMIT = 15.seconds

/**
 * Returns once the chain is synced and, where messages travel, somebody is there to exchange them with. A
 * connection reported earlier would only collect unanswered requests. Messages are given up on after
 * [MESSAGE_PEERS_LIMIT]: the rest of the chain works without them.
 */
internal suspend fun Flow<ChainLifecycle?>.awaitUsable(carriesMessages: Boolean) {
    first { it?.phase is ChainPhase.Ready }

    if (carriesMessages) {
        withTimeoutOrNull(MESSAGE_PEERS_LIMIT) { first { it != null && it.peers.statement > 0u } }
    }
}
