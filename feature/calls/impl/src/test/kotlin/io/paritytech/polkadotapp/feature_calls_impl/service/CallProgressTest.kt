@file:OptIn(ExperimentalCoroutinesApi::class)

package io.paritytech.polkadotapp.feature_calls_impl.service

import io.paritytech.polkadotapp.feature_calls_api.domain.models.CallStatus
import io.paritytech.polkadotapp.feature_calls_impl.state.CallDetail
import io.paritytech.polkadotapp.tools_media_connection_api.domain.models.PeerChannelConnectionState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class CallProgressTest {
    private val connectionState = MutableStateFlow(PeerChannelConnectionState.New)
    private val observed = mutableListOf<CallProgress>()

    @Test
    fun `call goes on when the connection comes back within the grace period`() = runTest {
        observeProgress()
        moveTo(PeerChannelConnectionState.Connected)

        moveTo(PeerChannelConnectionState.Disconnected)
        assertReconnecting()

        passTime(RECONNECT_GRACE_PERIOD - 1.seconds)
        moveTo(PeerChannelConnectionState.Connected)
        assertConnected()

        passTime(5.minutes)
        assertConnected()
        assertFalse(observed.any { it.status == CallStatus.Failed })
    }

    @Test
    fun `call fails when the connection does not come back within the grace period`() = runTest {
        observeProgress()
        moveTo(PeerChannelConnectionState.Connected)
        moveTo(PeerChannelConnectionState.Disconnected)

        passTime(RECONNECT_GRACE_PERIOD - 1.seconds)
        assertReconnecting()

        passTime(1.seconds)
        assertFailed()
    }

    @Test
    fun `grace period does not start over when the connection is only being retried`() = runTest {
        observeProgress()
        moveTo(PeerChannelConnectionState.Connected)
        moveTo(PeerChannelConnectionState.Disconnected)

        passTime(RECONNECT_GRACE_PERIOD - 1.seconds)
        moveTo(PeerChannelConnectionState.Connecting)
        assertReconnecting()

        passTime(1.seconds)
        assertFailed()
    }

    @Test
    fun `call fails at once when the connection failed or was closed`() = runTest {
        observeProgress()
        moveTo(PeerChannelConnectionState.Connected)
        moveTo(PeerChannelConnectionState.Disconnected)
        moveTo(PeerChannelConnectionState.Failed)
        assertFailed()

        moveTo(PeerChannelConnectionState.Connected)
        moveTo(PeerChannelConnectionState.Closed)
        assertFailed()
    }

    @Test
    fun `media renegotiation does not look like a reconnection`() = runTest {
        observeProgress()
        moveTo(PeerChannelConnectionState.Connected)
        moveTo(PeerChannelConnectionState.Connecting)

        assertConnected()
    }

    @Test
    fun `outgoing call is connecting as soon as it is answered`() = runTest {
        assertEquals(CallStatus.Requesting, outgoingStatus(isAnswered = false, isDelivered = false))
        assertEquals(CallStatus.Ringing, outgoingStatus(isAnswered = false, isDelivered = true))
        assertEquals(CallStatus.Connecting, outgoingStatus(isAnswered = true, isDelivered = true))
        assertEquals(CallStatus.Connecting, outgoingStatus(isAnswered = true, isDelivered = false))
    }

    private suspend fun outgoingStatus(isAnswered: Boolean, isDelivered: Boolean) =
        outgoingStatusBeforeConnected(flowOf(isAnswered), flowOf(isDelivered)).first()

    private fun TestScope.observeProgress() {
        callProgress(connectionState, statusBeforeConnected = flowOf(CallStatus.Connecting))
            .onEach { observed += it }
            .launchIn(backgroundScope)
        runCurrent()
    }

    private fun TestScope.moveTo(state: PeerChannelConnectionState) {
        connectionState.value = state
        runCurrent()
    }

    private fun TestScope.passTime(duration: Duration) {
        advanceTimeBy(duration)
        runCurrent()
    }

    private fun assertConnected() {
        assertTrue(observed.last().status is CallStatus.Connected)
        assertEquals(null, observed.last().detail)
    }

    private fun assertReconnecting() {
        assertTrue(observed.last().status is CallStatus.Connected)
        assertEquals(CallDetail.Reconnecting, observed.last().detail)
    }

    private fun assertFailed() = assertEquals(CallProgress(CallStatus.Failed, detail = null), observed.last())
}
