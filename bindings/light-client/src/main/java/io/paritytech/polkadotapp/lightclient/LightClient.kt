package io.paritytech.polkadotapp.lightclient

import android.content.Context
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import io.paritytech.polkadotapp.chains.multiNetwork.connection.DirectChainStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import timber.log.Timber
import uniffi.truapi_provider.ChainCloseReason
import uniffi.truapi_provider.ChainConnection
import uniffi.truapi_provider.ChainHealth
import uniffi.truapi_provider.ChainLifecycle
import uniffi.truapi_provider.ChainLifecycleListener
import uniffi.truapi_provider.ChainMessageListener
import uniffi.truapi_provider.ChainPhase
import uniffi.truapi_provider.ChainProvider
import uniffi.truapi_provider.ChainProviderException
import uniffi.truapi_provider.LightSpec
import uniffi.truapi_provider.stackLightSpecs
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.minutes

/**
 * The app's embedded light client for the Polkadot network. One per process: every connection to a chain
 * shares its sync, which [RunningChains] keeps going between one connection and the next. A chain that did
 * stop resumes from [LightClientStorage].
 */
@Singleton
class LightClient @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val storage: LightClientStorage,
    settings: LightClientSettings,
) {
    /** Read once: switching applies after a restart. */
    val isEnabled: Boolean = settings.isEnabled() && SUPPORTED_ABI in Build.SUPPORTED_ABIS

    private val chains = RunningChains(
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        keepFor = KEEP_RUNNING_FOR,
        hold = ::hold,
        beforeStop = ::saveDatabase,
    )

    private val provider by lazy {
        val link = asset("stack.link").decodeToString().trim()
        val descriptor = asset("stack.json")
        val specs = stackLightSpecs(link, descriptor).map { source ->
            LightSpec(source.genesisHash, asset(source.url.substringAfterLast('/')))
        }

        ChainProvider.forStackWithStorage(link, descriptor, specs, storage)
    }

    fun serves(genesisHash: String): Boolean = isEnabled && genesisHash.removePrefix("0x") in LIGHT_CLIENT_CHAINS

    /** Blocks while the stored state is read and the chain is added. */
    internal fun connect(genesisHash: String, listener: ChainMessageListener): OpenChain {
        val genesis = genesisHash.removePrefix("0x")
        val lifecycle = chains.acquire(genesis)
        val connection = try {
            add(genesis, listener)
        } catch (failed: Throwable) {
            chains.release(genesis)
            throw failed
        }

        return object : OpenChain {
            override fun send(message: String) = connection.send(message)

            override suspend fun awaitUsable() = lifecycle.awaitUsable(carriesMessages = genesis == PEOPLE)

            override fun close() {
                connection.disconnect()
                connection.destroy()
                chains.release(genesis)
            }
        }
    }

    internal fun observeStatuses(): Flow<List<DirectChainStatus>> = chains.observe().map { lifecycles ->
        LIGHT_CLIENT_CHAINS.map { (genesis, name) -> lifecycles[genesis].toStatus(name) }
    }

    /** Stores the finalized state of every running chain. A missed save only costs a colder start. */
    suspend fun saveDatabases() = chains.running.forEach { saveDatabase(it) }

    private suspend fun saveDatabase(genesis: String) {
        try {
            provider.saveDatabase(genesis.hexToByteArray())
        } catch (unsaved: ChainProviderException) {
            Timber.d(unsaved, "Light client state not saved for $genesis")
        }
    }

    // The connection is never used: having one is what keeps smoldot on the chain.
    private fun hold(genesis: String): ChainHold {
        val connection = add(genesis, SilentListener)
        val lifecycle = MutableStateFlow<ChainLifecycle?>(null)
        val name = LIGHT_CLIENT_CHAINS[genesis]
        val watch = try {
            provider.watchLifecycle(
                genesis.hexToByteArray(),
                object : ChainLifecycleListener {
                    override fun onLifecycle(state: ChainLifecycle) {
                        Timber.i("Light client, $name: ${state.toStatus(name.orEmpty())}")
                        lifecycle.value = state
                    }

                    override fun onEnded() = Unit
                }
            )
        } catch (failed: ChainProviderException) {
            connection.disconnect()
            connection.destroy()
            throw failed
        }

        return object : ChainHold {
            override val lifecycle = lifecycle

            override fun release() {
                watch.stop()
                watch.destroy()
                connection.disconnect()
                connection.destroy()
            }
        }
    }

    private fun add(genesis: String, listener: ChainMessageListener): ChainConnection = try {
        adder.submit(Callable { provider.connect(genesis.hexToByteArray(), listener) }).get()
    } catch (failed: ExecutionException) {
        throw failed.cause ?: failed
    }

    private fun asset(name: String): ByteArray = context.assets.open("light-client/$name").use { it.readBytes() }

    private companion object {
        const val SUPPORTED_ABI = "arm64-v8a"

        // Long enough to answer a message elsewhere and come back, short enough to spare the battery.
        val KEEP_RUNNING_FOR = 3.minutes

        // smoldot adds a chain on the calling thread and overflows the 1 MiB stack a JVM thread gets by default.
        const val ADD_CHAIN_STACK_BYTES = 8L shl 20

        val adder = Executors.newCachedThreadPool { task ->
            Thread(null, task, "light-client-add", ADD_CHAIN_STACK_BYTES).apply { isDaemon = true }
        }
    }
}

private object SilentListener : ChainMessageListener {
    override fun onMessage(message: String) = Unit

    override fun onClosed(reason: ChainCloseReason) = Unit
}

private fun ChainLifecycle?.toStatus(name: String) = DirectChainStatus(
    chainName = name,
    phase = when {
        this == null -> DirectChainStatus.Phase.STOPPED
        health is ChainHealth.Stalled -> DirectChainStatus.Phase.STALLED
        phase is ChainPhase.Ready -> DirectChainStatus.Phase.READY
        phase is ChainPhase.Syncing -> DirectChainStatus.Phase.SYNCING
        else -> DirectChainStatus.Phase.CONNECTING
    },
    peers = this?.peers?.blockAnnounces?.toInt() ?: 0,
    messagePeers = this?.peers?.statement?.toInt() ?: 0,
)

private const val PEOPLE = "67fa177a097bfa18f77ea95ab56e9bcdfeb0e5b8a40e46298bb93e16b6fc5008"

internal val LIGHT_CLIENT_CHAINS = mapOf(
    "91b171bb158e2d3848fa23a9f1c25182fb8e20313b2c1eb49219da7a70ce90c3" to "Relay",
    "68d56f15f85d3136970ec16946040bc1752654e906147f7e43e9d539d7c3de2f" to "Asset Hub",
    PEOPLE to "People",
    "2761c95259d59e55ae3daf756c1413b46e45a5a2987299f8ef8e5d8e4776cbc4" to "Bulletin",
)
