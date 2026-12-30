package io.paritytech.polkadotapp.feature_statement_store_impl.domain.sessions

import android.util.Log
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.paritytech.polkadotapp.common.utils.InformationSize.Companion.bytes
import io.paritytech.polkadotapp.feature_statement_store_api.domain.models.CommunicationSessionEvent
import io.paritytech.polkadotapp.feature_statement_store_api.domain.models.CommunicationSessionEvent.NewMessagesReceived
import io.paritytech.polkadotapp.feature_statement_store_api.domain.models.IncomingRequestAcknowledgement
import io.paritytech.polkadotapp.feature_statement_store_api.domain.models.IncomingRequestResponsePolicy
import io.paritytech.polkadotapp.feature_statement_store_api.domain.models.PendingMessageReplacementPolicy
import io.paritytech.polkadotapp.feature_statement_store_api.domain.models.StatementLifetime
import io.paritytech.polkadotapp.feature_statement_store_impl.domain.models.StatementTransportEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class RealCommunicationSessionAcknowledgementTest {
    private class FakeTransport : CommunicationTransport {
        val incoming = mutableListOf<StatementTransportEvent>()
        val live = MutableSharedFlow<Result<List<StatementTransportEvent>>>()
        val responses = mutableListOf<StatementTransportEvent.Response>()

        val acknowledged get() = responses.map { it.requestId }

        override suspend fun fetchOutgoing(): Result<List<StatementTransportEvent>> = Result.success(responses.toList())

        override suspend fun fetchIncoming(): Result<List<StatementTransportEvent>> = Result.success(incoming.toList())

        override fun subscribeIncoming(): Flow<Result<List<StatementTransportEvent>>> = live

        override suspend fun submitRequest(request: StatementTransportEvent.Request): Result<Unit> = Result.success(Unit)

        override suspend fun submitResponse(response: StatementTransportEvent.Response): Result<Unit> {
            responses += response
            return Result.success(Unit)
        }
    }

    private val transport = FakeTransport()

    @Before
    fun setUp() {
        mockkStatic(Log::class)
        every { Log.d(any(), any()) } returns 0
    }

    @After
    fun tearDown() {
        unmockkStatic(Log::class)
    }

    @Test
    fun `a request is acknowledged only once it was handled`() = runTest {
        transport.incoming += request("first")
        session().onMessages {
            delay(10.seconds)
            it.onHandled(Result.success(Unit))
        }

        advanceTimeBy(9.seconds)
        assertTrue(transport.acknowledged.isEmpty())

        advanceTimeBy(2.seconds)
        assertEquals(listOf("first"), transport.acknowledged)
    }

    @Test
    fun `a request that could not be handled is delivered again and then acknowledged`() = runTest {
        transport.incoming += request("first")
        var deliveries = 0
        session().onMessages {
            deliveries++
            it.onHandled(if (deliveries == 1) Result.failure(IllegalStateException("disk full")) else Result.success(Unit))
        }

        runCurrent()
        assertEquals(1, deliveries)
        assertTrue(transport.acknowledged.isEmpty())

        advanceTimeBy(1.minutes)
        assertEquals(2, deliveries)
        assertEquals(listOf("first"), transport.acknowledged)
    }

    @Test
    fun `a request that keeps failing is delivered again at a slow pace`() = runTest {
        transport.incoming += request("first")
        var deliveries = 0
        session().onMessages {
            deliveries++
            it.onHandled(Result.failure(IllegalStateException("disk full")))
        }

        advanceTimeBy(10.minutes)

        assertTrue("deliveries: $deliveries", deliveries in 5..20)
        assertTrue(transport.acknowledged.isEmpty())
    }

    @Test
    fun `a session closed while handling acknowledges nothing`() = runTest {
        transport.incoming += request("first")
        val sessionScope = CoroutineScope(backgroundScope.coroutineContext + SupervisorJob())
        session(scope = sessionScope).onMessages {
            delay(10.seconds)
            it.onHandled(Result.success(Unit))
        }
        runCurrent()

        sessionScope.cancel()
        advanceTimeBy(1.minutes)

        assertTrue(transport.acknowledged.isEmpty())
    }

    @Test
    fun `a slow handler does not stop outgoing messages, and requests keep their order`() = runTest {
        val session = session()
        session.onMessages {
            delay(10.seconds)
            it.onHandled(Result.success(Unit))
        }
        var sent = 0
        session.subscribeEvents()
            .filterIsInstance<CommunicationSessionEvent.MessagesSentSuccessfully>()
            .onEach { sent++ }
            .launchIn(backgroundScope)
        runCurrent()
        transport.live.emit(Result.success(listOf(request("first"))))
        transport.live.emit(Result.success(listOf(request("second"))))
        runCurrent()

        session.sendMessage(byteArrayOf(9))
        advanceTimeBy(11.seconds)
        assertEquals(1, sent)
        assertEquals(listOf("first"), transport.acknowledged)

        advanceTimeBy(10.seconds)
        assertEquals(listOf("first", "second"), transport.acknowledged)
    }

    @Test
    fun `a session that acknowledges on receipt does not wait for its listener`() = runTest {
        transport.incoming += request("first")
        session(IncomingRequestAcknowledgement.ON_RECEIPT)

        runCurrent()

        assertEquals(listOf("first"), transport.acknowledged)
    }

    private fun request(id: String) =
        StatementTransportEvent.Request(requestId = id, expiry = 1uL, messages = listOf(id.toByteArray()))

    context(testScope: TestScope)
    private fun RealCommunicationSession.onMessages(handle: suspend (NewMessagesReceived) -> Unit) {
        subscribeEvents()
            .filterIsInstance<NewMessagesReceived>()
            .onEach(handle)
            .launchIn(testScope.backgroundScope)
    }

    private fun TestScope.session(
        acknowledgement: IncomingRequestAcknowledgement = IncomingRequestAcknowledgement.AFTER_HANDLING,
        scope: CoroutineScope = backgroundScope,
    ) = RealCommunicationSession(
        topics = mockk(relaxed = true),
        communicationTransport = transport,
        encryption = mockk(relaxed = true),
        maxStatementSize = 1000.bytes,
        compactor = null,
        responsePolicy = IncomingRequestResponsePolicy.Always,
        replacementPolicy = PendingMessageReplacementPolicy.AlwaysKeep,
        statementLifetime = StatementLifetime.Permanent,
        acknowledgement = acknowledgement,
        scope = scope,
    )
}
