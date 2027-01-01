package io.paritytech.polkadotapp.chains.multiNetwork.connection

import com.neovisionaries.ws.client.WebSocketFactory
import io.novasama.substrate_sdk_android.wsrpc.SocketService
import io.novasama.substrate_sdk_android.wsrpc.executeAsync
import io.novasama.substrate_sdk_android.wsrpc.interceptor.WebSocketResponseInterceptor
import io.novasama.substrate_sdk_android.wsrpc.interceptor.WebSocketResponseInterceptor.ResponseDelivery
import io.novasama.substrate_sdk_android.wsrpc.networkStateFlow
import io.novasama.substrate_sdk_android.wsrpc.response.RpcResponse
import io.novasama.substrate_sdk_android.wsrpc.state.SocketStateMachine.State
import io.paritytech.polkadotapp.chains.multiNetwork.chain.model.Chain
import io.paritytech.polkadotapp.chains.multiNetwork.connection.autobalance.NodeAutobalancer
import io.paritytech.polkadotapp.chains.network.rpc.StateRuntimeVersionRequest
import io.paritytech.polkadotapp.common.data.network.SocketServiceFactory
import io.paritytech.polkadotapp.common.utils.network.NetworkStateService
import io.paritytech.polkadotapp.common.utils.runCancellableCatching
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import java.util.Optional
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import kotlin.jvm.optionals.getOrNull
import kotlin.random.Random
import kotlin.time.Duration.Companion.seconds

@Singleton
class ChainConnectionFactory @Inject constructor(
    private val refCounter: ChainConnectionRefCounter,
    private val nodeAutobalancer: NodeAutobalancer,
    private val socketServiceProvider: Provider<SocketService>,
    private val socketServiceFactory: SocketServiceFactory,
    private val directConnection: Optional<DirectConnection>,
    private val networkStateService: NetworkStateService,
    private val shortLivedConnectionDetector: ShortLivedConnectionDetector,
) {
    suspend fun create(chain: Chain): ChainConnection {
        return create(chain, directConnection.getOrNull()?.socketFactoryFor(chain.genesisHash.value.toHexString()))
    }

    suspend fun createThroughServer(chain: Chain): ChainConnection = create(chain, directFactory = null)

    private suspend fun create(chain: Chain, directFactory: WebSocketFactory?): ChainConnection {

        val connection = ChainConnection(
            socketService = directFactory?.let(socketServiceFactory::create) ?: socketServiceProvider.get(),
            refCounter = refCounter,
            nodeAutobalancer = nodeAutobalancer,
            chain = chain,
            networkStateService = networkStateService,
            shortLivedConnectionDetector = shortLivedConnectionDetector,
            isDirect = directFactory != null,
        )

        connection.setup()

        return connection
    }
}

private const val INFURA_ERROR_CODE = -32005
private const val ALCHEMY_ERROR_CODE = 429

private const val BLUST_CAPACITY_ERROR_CODE = -32098
private const val BLUST_RATE_LIMIT_ERROR_CODE = -32097

private val RATE_LIMIT_ERROR_CODES =
    listOf(
        INFURA_ERROR_CODE,
        ALCHEMY_ERROR_CODE,
        BLUST_CAPACITY_ERROR_CODE,
        BLUST_RATE_LIMIT_ERROR_CODE
    )

private const val RECONNECT_JITTER_MAX_MILLIS = 750L

private const val NETWORK_RECONNECT_DEBOUNCE_MILLIS = 1_000L

private val ALIVE_CHECK_TIMEOUT = 5.seconds

class ChainConnection internal constructor(
    val socketService: SocketService,
    private val refCounter: ChainConnectionRefCounter,
    nodeAutobalancer: NodeAutobalancer,
    private val chain: Chain,
    private val networkStateService: NetworkStateService,
    shortLivedConnectionDetector: ShortLivedConnectionDetector,
    /** Reaches the chain without a server; see [DirectConnection]. */
    val isDirect: Boolean,
) : CoroutineScope by CoroutineScope(Dispatchers.Default),
    WebSocketResponseInterceptor {
    val state = socketService.networkStateFlow()
        .stateIn(scope = this, started = SharingStarted.Eagerly, initialValue = State.Disconnected)

    private val responseRequiresNodeChangeFlow = MutableSharedFlow<Unit>(replay = 0, extraBufferCapacity = 1)

    private val nodeChangeSignal = merge(
        state.nodeChangeEvents(),
        shortLivedConnectionDetector.nodeChangeEvents(state),
        responseRequiresNodeChangeFlow
    ).shareIn(scope = this, started = SharingStarted.Eagerly)

    private val availableNodes = MutableStateFlow(chain.nodes)

    private val currentUrl =
        nodeAutobalancer.connectionUrlFlow(
            chainId = chain.id,
            changeConnectionEventFlow = nodeChangeSignal,
            availableNodesFlow = availableNodes,
        )
            .shareIn(scope = this, started = SharingStarted.Eagerly, replay = 1)

    internal suspend fun setup() {
        socketService.setInterceptor(this)

        observeCurrentNode()

        launch {
            refCounter.shouldConnectionBeEnabled(chain.id)
                .distinctUntilChanged()
                .collectLatest { shouldBeEnabled ->
                    if (shouldBeEnabled) {
                        delay(Random.nextLong(RECONNECT_JITTER_MAX_MILLIS))
                        socketService.resume()
                    } else {
                        socketService.pause()
                    }
                }
        }

        observeNetworkForReconnect()
        // A direct connection is silent while it catches up, and replacing it would start that over.
        if (!isDirect) observeDeadSocket()
    }

    private fun observeNetworkForReconnect() {
        networkStateService.isNetworkAvailable
            .debounce(NETWORK_RECONNECT_DEBOUNCE_MILLIS)
            .drop(1)
            .filter { isAvailable -> isAvailable }
            .onEach { reconnectNow() }
            .launchIn(this)
    }

    private fun observeDeadSocket() {
        DeadSocketDetector().deadSocketEvents(
            isConnected = state.map { it is State.Connected },
            activeNetwork = networkStateService.activeNetwork,
            probe = ::awaitAnyAnswer,
        )
            .onEach {
                (state.value as? State.Connected)?.let {
                    Timber.i("${chain.name}: the socket went silent, replacing it")
                    socketService.switchUrl(it.url)
                }
            }
            .launchIn(this)
    }

    /** Skips the wait for the next attempt. */
    fun reconnectNow() {
        (state.value as? State.WaitingForReconnect)?.let { socketService.switchUrl(it.url) }
    }

    /**
     * Returns once the node answers, replacing a socket that only looks connected: while the phone sleeps the
     * path can die without anybody noticing. Never returns if the connection stays unavailable.
     */
    suspend fun ensureAlive() {
        val current = state.value
        if (!isDirect && current is State.Connected && withTimeoutOrNull(ALIVE_CHECK_TIMEOUT) { awaitAnyAnswer() } == null) {
            Timber.i("${chain.name}: no answer after sleeping, replacing the socket")
            socketService.switchUrl(current.url)
            state.first { it !is State.Connected }
        } else {
            reconnectNow()
        }
        state.first { it is State.Connected }
    }

    // An error is an answer too; a dropped socket is already handled by the reconnector.
    private suspend fun awaitAnyAnswer() {
        runCancellableCatching { socketService.executeAsync(StateRuntimeVersionRequest()) }
    }

    private suspend fun observeCurrentNode() {
        val firstNodeUrl = currentUrl.first()?.saturatedUrl ?: return
        socketService.start(firstNodeUrl, remainPaused = true)

        // A direct connection finds its own peers: another address would only close it.
        if (isDirect) return

        currentUrl
            .mapNotNull { it?.saturatedUrl }
            .filter { nodeUrl -> actualUrl() != nodeUrl }
            .onEach { nodeUrl -> socketService.switchUrl(nodeUrl) }
            .onEach { nodeUrl -> Timber.d("Switching node in ${chain.name} to $nodeUrl") }
            .launchIn(this)
    }

    fun considerUpdateNodes(nodes: Chain.Nodes) {
        availableNodes.value = nodes
    }

    fun finish() {
        cancel()

        socketService.stop()
    }

    private suspend fun actualUrl(): String? {
        return when (val stateSnapshot = state.first()) {
            is State.WaitingForReconnect -> stateSnapshot.url
            is State.Connecting -> stateSnapshot.url
            is State.Connected -> stateSnapshot.url
            State.Disconnected -> null
            is State.Paused -> stateSnapshot.url
        }
    }

    private fun Flow<State>.nodeChangeEvents(): Flow<Unit> = flow {
        val rotationPolicy = NodeRotationPolicy()

        collect { stateValue ->
            when (stateValue) {
                is State.Connected -> rotationPolicy.onConnected()
                is State.WaitingForReconnect ->
                    if (rotationPolicy.shouldRotate(stateValue.attempt, networkStateService.isNetworkAvailable.value)) emit(Unit)

                else -> Unit
            }
        }
    }

    override fun onRpcResponseReceived(rpcResponse: RpcResponse): ResponseDelivery {
        val error = rpcResponse.error

        return if (!isDirect && error != null && error.code in RATE_LIMIT_ERROR_CODES) {
            Timber.d("Received rate limit exceeded error code in rpc response. Switching to another node")

            responseRequiresNodeChangeFlow.tryEmit(Unit)

            ResponseDelivery.DROP
        } else {
            ResponseDelivery.DELIVER_TO_SENDER
        }
    }
}
