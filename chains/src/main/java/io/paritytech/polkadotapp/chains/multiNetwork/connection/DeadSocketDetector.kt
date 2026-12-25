package io.paritytech.polkadotapp.chains.multiNetwork.connection

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

/**
 * Notices sockets that look connected but no longer carry anything: the phone moved to another network, or
 * the path died without a goodbye. The SDK sends pings but never checks that they are answered.
 */
internal class DeadSocketDetector {
    /** @param probe returns once the node answered anything at all. */
    fun deadSocketEvents(
        isConnected: Flow<Boolean>,
        activeNetwork: Flow<Long?>,
        probe: suspend () -> Unit,
    ): Flow<Unit> = channelFlow {
        launch {
            activeNetwork
                .filterNotNull()
                .distinctUntilChanged()
                .drop(1)
                .debounce(NETWORK_SETTLE_TIME)
                .collect { send(Unit) }
        }

        isConnected.distinctUntilChanged().collectLatest { connected ->
            while (connected) {
                delay(PROBE_INTERVAL)
                withTimeoutOrNull(PROBE_TIMEOUT) { probe() } ?: send(Unit)
            }
        }
    }

    private companion object {
        val PROBE_INTERVAL = 60.seconds
        val PROBE_TIMEOUT = 15.seconds
        val NETWORK_SETTLE_TIME = 1.seconds
    }
}
