package io.paritytech.polkadotapp.chains.multiNetwork.connection

import com.neovisionaries.ws.client.WebSocketFactory
import kotlinx.coroutines.flow.Flow

/** Reaches chains without going through an RPC server. Only debug builds provide one. */
interface DirectConnection {
    fun isEnabled(): Boolean

    /** Applies after the app restarts. */
    fun setEnabled(enabled: Boolean)

    /** Null when the chain goes through its usual nodes. */
    fun socketFactoryFor(genesisHash: String): WebSocketFactory?

    fun observeStatuses(): Flow<List<DirectChainStatus>>
}

data class DirectChainStatus(
    val chainName: String,
    val phase: Phase,
    val peers: Int,
    val messagePeers: Int,
) {
    enum class Phase { STOPPED, CONNECTING, SYNCING, READY, STALLED }
}
