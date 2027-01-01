package io.paritytech.polkadotapp.feature_statement_store_impl.data

import com.google.gson.Gson
import io.novasama.substrate_sdk_android.encrypt.SignatureWrapper
import io.novasama.substrate_sdk_android.extensions.toHexString
import io.novasama.substrate_sdk_android.koltinx_serialization_scale.binary.BinaryScale
import io.novasama.substrate_sdk_android.wsrpc.SocketService
import io.novasama.substrate_sdk_android.wsrpc.request.DeliveryType
import io.novasama.substrate_sdk_android.wsrpc.request.runtime.RuntimeRequest
import io.novasama.substrate_sdk_android.wsrpc.response.RpcResponse
import io.novasama.substrate_sdk_android.wsrpc.subscription.response.SubscriptionChange
import io.paritytech.polkadotapp.chains.multiNetwork.ChainRegistry
import io.paritytech.polkadotapp.chains.multiNetwork.KnownChains
import io.paritytech.polkadotapp.chains.multiNetwork.connection.ChainConnection
import io.paritytech.polkadotapp.common.utils.KeepAwake
import io.paritytech.polkadotapp.feature_statement_store_api.data.Statement
import io.paritytech.polkadotapp.feature_statement_store_api.data.StatementSubmitError
import io.paritytech.polkadotapp.feature_statement_store_api.data.TopicFilter
import io.paritytech.polkadotapp.feature_statement_store_api.data.models.StatementStoreMessageProof
import io.paritytech.polkadotapp.feature_statement_store_impl.data.models.scale.toRemote
import io.paritytech.polkadotapp.test_shared.any
import io.paritytech.polkadotapp.test_shared.whenever
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToByteArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito.mock

class RealStatementStoreServiceTest {
    private val chainRegistry: ChainRegistry = mock(ChainRegistry::class.java)
    private val connection: ChainConnection = mock(ChainConnection::class.java)
    private val socketService: SocketService = mock(SocketService::class.java)
    private val service = RealStatementStoreService(
        chainRegistry,
        KnownChains(people = PEOPLE, assetHub = "hub", bulletIn = "bulletin", hydration = null),
        Gson(),
        mock(KeepAwake::class.java),
    )

    @Before
    fun setUp() = runBlocking<Unit> {
        whenever(chainRegistry.getConnection(PEOPLE)).thenReturn(connection)
        whenever(chainRegistry.getServerConnection(PEOPLE)).thenReturn(connection)
        whenever(connection.socketService).thenReturn(socketService)
    }

    // A light client parses every hex parameter strictly and rejects one without the 0x prefix, which
    // a full node accepts, so a missing prefix only shows on the light client: no message is sent.
    @Test
    fun `a submitted statement is sent as 0x-prefixed hex`() = runBlocking<Unit> {
        val sent = mutableListOf<RuntimeRequest>()
        whenever(socketService.executeRequest(any<RuntimeRequest>(), any<DeliveryType>(), any())).thenAnswer { invocation ->
            sent += invocation.getArgument<RuntimeRequest>(0)
            invocation.getArgument<SocketService.ResponseListener<RpcResponse>>(2)
                .onNext(RpcResponse(jsonrpc = "2.0", result = mapOf("status" to "new"), id = 1, error = null))
            mock(SocketService.Cancellable::class.java)
        }

        service.submitStatementOnce(statement()).getOrThrow()

        val encoded = sent.single().params.single() as String
        assertEquals("0x", encoded.take(2))
    }

    @Test
    fun `a refusal by a node is reported although the direct connection passed the statement on`() = runBlocking<Unit> {
        val direct = connectionAnswering(mapOf("status" to "new"))
        val server = connectionAnswering(mapOf("status" to "rejected", "reason" to "accountFull", "submitted_expiry" to 1, "min_expiry" to 2))
        whenever(direct.isDirect).thenReturn(true)
        whenever(chainRegistry.getConnection(PEOPLE)).thenReturn(direct)
        whenever(chainRegistry.getServerConnection(PEOPLE)).thenReturn(server)

        assertTrue(service.submitStatementOnce(statement()).exceptionOrNull() is StatementSubmitError.NoRoom)
    }

    private fun connectionAnswering(result: Any): ChainConnection {
        val socket = mock(SocketService::class.java)
        whenever(socket.executeRequest(any<RuntimeRequest>(), any<DeliveryType>(), any())).thenAnswer { invocation ->
            invocation.getArgument<SocketService.ResponseListener<RpcResponse>>(2)
                .onNext(RpcResponse(jsonrpc = "2.0", result = result, id = 1, error = null))
            mock(SocketService.Cancellable::class.java)
        }
        val answering = mock(ChainConnection::class.java)
        whenever(answering.socketService).thenReturn(socket)
        return answering
    }

    @Test
    fun `statements that cannot be read do not hide the others`() = runBlocking<Unit> {
        val good = BinaryScale.encodeToByteArray(statement().toRemote()).toHexString(withPrefix = true)
        val page = """{"jsonrpc":"2.0","method":"statement","params":{"subscription":"1","result":
            {"event":"newStatements","data":{"statements":["0x00","0xffff","nonsense","$good"],"remaining":0}}}}"""
        val change = Gson().fromJson(page, SubscriptionChange::class.java)
        whenever(connection.socketService).thenReturn(answeringWith(change))

        val statements = service.fetchStatements(TopicFilter.MatchAll(emptyList())).getOrThrow()

        assertEquals(listOf<Byte>(1), statements.single().body.data.toList())
    }

    @Suppress("UNCHECKED_CAST")
    private fun answeringWith(change: SubscriptionChange): SocketService = mock(SocketService::class.java) { invocation ->
        invocation.arguments.filterIsInstance<SocketService.ResponseListener<*>>().forEach {
            (it as SocketService.ResponseListener<SubscriptionChange>).onNext(change)
        }
        if (invocation.method.returnType == SocketService.Cancellable::class.java) mock(SocketService.Cancellable::class.java) else null
    }

    private fun statement() = Statement(
        proof = StatementStoreMessageProof(SignatureWrapper.Sr25519(ByteArray(64)), ByteArray(32)),
        body = Statement.Body(expiry = 1u, data = byteArrayOf(1)),
    )

    private companion object {
        const val PEOPLE = "people"
    }
}
