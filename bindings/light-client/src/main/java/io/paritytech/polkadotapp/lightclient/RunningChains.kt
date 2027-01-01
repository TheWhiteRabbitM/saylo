package io.paritytech.polkadotapp.lightclient

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import uniffi.truapi_provider.ChainLifecycle
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration

/** Keeps one chain synced, whoever else is connected to it, until [release]. */
internal interface ChainHold {
    val lifecycle: StateFlow<ChainLifecycle?>

    fun release()
}

/**
 * smoldot stops a chain as soon as its last connection closes, and starting it again means finding peers and
 * catching up once more. This holds every chain for [keepFor] after its last user, so switching app or a
 * connection reopened a moment later finds it still synced.
 */
internal class RunningChains(
    private val scope: CoroutineScope,
    private val keepFor: Duration,
    private val hold: (genesis: String) -> ChainHold,
    private val beforeStop: suspend (genesis: String) -> Unit,
) {
    private class Chain {
        var users = 0
        var hold: ChainHold? = null
        var stopping: Job? = null
    }

    private val chains = ConcurrentHashMap<String, Chain>()
    private val held = MutableStateFlow<Map<String, StateFlow<ChainLifecycle?>>>(emptyMap())

    val running: Set<String> get() = held.value.keys

    /** Blocks while the chain is added, if it is not running yet. */
    fun acquire(genesis: String): StateFlow<ChainLifecycle?> {
        val chain = chains.getOrPut(genesis) { Chain() }

        return synchronized(chain) {
            val current = chain.hold ?: hold(genesis).also { started ->
                chain.hold = started
                held.update { it + (genesis to started.lifecycle) }
            }
            chain.users += 1
            chain.stopping?.cancel()
            chain.stopping = null
            current.lifecycle
        }
    }

    fun release(genesis: String) {
        val chain = chains[genesis] ?: return

        synchronized(chain) {
            chain.users -= 1
            if (chain.users == 0) chain.stopping = scope.launch { stopLater(genesis, chain) }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(): Flow<Map<String, ChainLifecycle?>> = held.flatMapLatest { lifecycles ->
        if (lifecycles.isEmpty()) {
            flowOf(emptyMap())
        } else {
            combine(lifecycles.map { (genesis, lifecycle) -> lifecycle.pairedWith(genesis) }) { it.toMap() }
        }
    }

    private suspend fun stopLater(genesis: String, chain: Chain) {
        delay(keepFor)
        beforeStop(genesis)

        synchronized(chain) {
            // Taken again while the state was being saved.
            if (chain.users > 0) return
            chain.hold?.release()
            chain.hold = null
            held.update { it - genesis }
        }
    }

    private fun StateFlow<ChainLifecycle?>.pairedWith(genesis: String): Flow<Pair<String, ChainLifecycle?>> =
        combine(flowOf(genesis)) { lifecycle, key -> key to lifecycle }
}
