package io.paritytech.polkadotapp.feature_statement_store_impl.domain.sessions

import android.util.Log
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.paritytech.polkadotapp.common.utils.InformationSize.Companion.bytes
import io.paritytech.polkadotapp.feature_statement_store_api.domain.models.CommunicationSessionEvent
import io.paritytech.polkadotapp.feature_statement_store_api.domain.models.IncomingRequestAcknowledgement
import io.paritytech.polkadotapp.feature_statement_store_api.domain.models.IncomingRequestResponsePolicy
import io.paritytech.polkadotapp.feature_statement_store_api.domain.models.PendingMessageReplacementPolicy
import io.paritytech.polkadotapp.feature_statement_store_api.domain.models.StatementLifetime
import io.paritytech.polkadotapp.feature_statement_store_impl.domain.models.StatementTransportEvent
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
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

@OptIn(ExperimentalCoroutinesApi::class)
class RealCommunicationSessionRetryTest {
    private class FakeTransport : CommunicationTransport {
        var isOnline = true
        var attempts = 0
        val stored = mutableListOf<StatementTransportEvent.Request>()

        override suspend fun fetchOutgoing(): Result<List<StatementTransportEvent>> = whenOnline { stored.toList() }

        override suspend fun fetchIncoming(): Result<List<StatementTransportEvent>> = whenOnline { emptyList() }

        override fun subscribeIncoming(): Flow<Result<List<StatementTransportEvent>>> = emptyFlow()

        override suspend fun submitRequest(request: StatementTransportEvent.Request): Result<Unit> {
            attempts++
            return whenOnline {
                stored.clear()
                stored += request
            }
        }

        override suspend fun submitResponse(response: StatementTransportEvent.Response): Result<Unit> = whenOnline {}

        private fun <T> whenOnline(block: () -> T): Result<T> =
            if (isOnline) Result.success(block()) else Result.failure(IllegalStateException("offline"))
    }

    private val transport = FakeTransport()
    private val message = byteArrayOf(1, 2, 3)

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
    fun `a message sent while offline goes out once when the connection returns`() = runTest {
        val session = session()
        val confirmed = mutableListOf<ByteArray>()
        session.subscribeEvents()
            .onEach { if (it is CommunicationSessionEvent.MessagesSentSuccessfully) confirmed += it.messages }
            .launchIn(backgroundScope)
        runCurrent()

        transport.isOnline = false
        session.sendMessage(message)
        advanceTimeBy(5.minutes)
        assertTrue(transport.stored.isEmpty())

        transport.isOnline = true
        advanceTimeBy(2.minutes)

        assertEquals(1, transport.stored.single().messages.size)
        assertTrue(transport.stored.single().messages.single().contentEquals(message))
        assertEquals(1, confirmed.size)
    }

    @Test
    fun `a session opened while offline starts when the connection returns`() = runTest {
        transport.isOnline = false
        val session = session()
        session.sendMessage(message)
        advanceTimeBy(5.minutes)

        transport.isOnline = true
        advanceTimeBy(2.minutes)

        assertTrue(transport.stored.single().messages.single().contentEquals(message))
    }

    @Test
    fun `a submission that keeps being refused is retried at a slow pace`() = runTest {
        val refusing = object : CommunicationTransport by transport {
            var attempts = 0

            override suspend fun submitRequest(request: StatementTransportEvent.Request): Result<Unit> {
                attempts++
                return Result.failure(IllegalStateException("refused"))
            }
        }
        session(refusing).sendMessage(message)

        advanceTimeBy(10.minutes)

        assertTrue("attempts: ${refusing.attempts}", refusing.attempts in 5..20)
    }

    private fun TestScope.session(communicationTransport: CommunicationTransport = transport) = RealCommunicationSession(
        topics = mockk(relaxed = true),
        communicationTransport = communicationTransport,
        encryption = mockk(relaxed = true),
        maxStatementSize = 1000.bytes,
        compactor = null,
        responsePolicy = IncomingRequestResponsePolicy.Always,
        replacementPolicy = PendingMessageReplacementPolicy.AlwaysKeep,
        statementLifetime = StatementLifetime.Permanent,
        acknowledgement = IncomingRequestAcknowledgement.ON_RECEIPT,
        scope = backgroundScope,
    )
}
