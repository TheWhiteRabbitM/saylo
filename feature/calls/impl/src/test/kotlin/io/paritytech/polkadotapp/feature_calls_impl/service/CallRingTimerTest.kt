@file:OptIn(ExperimentalCoroutinesApi::class)

package io.paritytech.polkadotapp.feature_calls_impl.service

import io.paritytech.polkadotapp.feature_calls_api.domain.ExternalCallSignaling
import io.paritytech.polkadotapp.feature_calls_api.domain.models.CallDirection
import io.paritytech.polkadotapp.feature_calls_api.domain.models.CallStatus
import io.paritytech.polkadotapp.feature_calls_impl.state.CallDetail
import io.paritytech.polkadotapp.feature_calls_impl.state.RealCallStateTracker
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class CallRingTimerTest {
    private val callStateHolder = RealCallStateTracker()
    private val signaling = mock(ExternalCallSignaling::class.java)
    private val timer = CallRingTimer(callStateHolder, signaling)

    @Test
    fun `incoming call stops ringing without a close signal when nobody answers`() = runTest {
        withCall(CallDirection.Incoming)
        val timedOut = async { timer.endIfUnanswered(OFFER_ID) }

        passTime(INCOMING_RING_TIMEOUT - 1.seconds)
        assertEquals(CallStatus.Ringing, currentStatus())

        passTime(1.seconds)
        assertEquals(CallStatus.Ended, currentStatus())
        assertTrue(timedOut.await())
        verifyNoCloseSignalSent()
    }

    @Test
    fun `outgoing call sends the close signal and reports no answer when nobody answers`() = runTest {
        withCall(CallDirection.Outgoing)
        val timedOut = async { timer.endIfUnanswered(OFFER_ID) }

        passTime(OUTGOING_RING_TIMEOUT - 1.seconds)
        assertEquals(CallStatus.Requesting, currentStatus())

        passTime(1.seconds)
        assertEquals(CallStatus.Ended, currentStatus())
        assertEquals(CallDetail.NoAnswer, callStateHolder.observeTrackedCall().first()?.detail)
        assertTrue(timedOut.await())
        verifyCloseSignalSent()
    }

    @Test
    fun `outgoing call rings longer than the other phone when it is delivered late`() = runTest {
        withCall(CallDirection.Outgoing)
        val timedOut = async { timer.endIfUnanswered(OFFER_ID) }

        passTime(OUTGOING_RING_TIMEOUT - 1.seconds)
        callStateHolder.updateStatus(CallStatus.Ringing)
        passTime(INCOMING_RING_TIMEOUT)
        assertEquals(CallStatus.Ringing, currentStatus())

        passTime(OUTGOING_RING_TIMEOUT - INCOMING_RING_TIMEOUT)
        assertEquals(CallStatus.Ended, currentStatus())
        assertTrue(timedOut.await())
    }

    @Test
    fun `incoming call is never cut when it was answered before the timeout`() = runTest {
        withCall(CallDirection.Incoming)
        val timedOut = async { timer.endIfUnanswered(OFFER_ID) }

        passTime(INCOMING_RING_TIMEOUT - 1.seconds)
        assertTrue(callStateHolder.answerIfRinging(OFFER_ID))
        passTime(10.minutes)

        assertEquals(CallStatus.Connecting, currentStatus())
        assertFalse(timedOut.await())
        verifyNoCloseSignalSent()
    }

    @Test
    fun `outgoing call is never cut when it was answered before the timeout`() = runTest {
        withCall(CallDirection.Outgoing)
        val timedOut = async { timer.endIfUnanswered(OFFER_ID) }

        callStateHolder.updateStatus(CallStatus.Ringing)
        passTime(OUTGOING_RING_TIMEOUT - 1.seconds)
        callStateHolder.updateStatus(CallStatus.Connecting)
        passTime(10.minutes)

        assertEquals(CallStatus.Connecting, currentStatus())
        assertFalse(timedOut.await())
        verifyNoCloseSignalSent()
    }

    private fun withCall(direction: CallDirection) {
        callStateHolder.initCall(CHAT_ID, OFFER_ID, direction, initiatedWithVideo = false)
    }

    private fun currentStatus() = callStateHolder.getActiveCall()?.status

    private fun TestScope.passTime(duration: Duration) {
        runCurrent()
        advanceTimeBy(duration)
        runCurrent()
    }

    private suspend fun verifyCloseSignalSent() = verify(signaling).sendCloseSignal(OFFER_ID, CHAT_ID)

    private fun verifyNoCloseSignalSent() = verifyNoInteractions(signaling)

    private companion object {
        const val OFFER_ID = "offer"
        val CHAT_ID = ChatId.fromRawValue(ByteArray(32))
    }
}
