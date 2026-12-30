package io.paritytech.polkadotapp.feature_calls_impl.state

import io.paritytech.polkadotapp.feature_calls_api.domain.models.CallDirection
import io.paritytech.polkadotapp.feature_calls_api.domain.models.CallStatus
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RealCallStateTrackerTest {
    private val tracker = RealCallStateTracker()

    @Test
    fun `call cannot be answered when it already timed out`() {
        withIncomingCall()

        assertTrue(tracker.endIfRinging(OFFER_ID))
        assertFalse(tracker.answerIfRinging(OFFER_ID))
        assertEquals(CallStatus.Ended, tracker.getActiveCall()?.status)
    }

    @Test
    fun `call does not time out when it was answered`() {
        withIncomingCall()

        assertTrue(tracker.answerIfRinging(OFFER_ID))
        assertFalse(tracker.endIfRinging(OFFER_ID))
        assertEquals(CallStatus.Connecting, tracker.getActiveCall()?.status)
    }

    @Test
    fun `another call does not time out when the timer belongs to an older one`() {
        withIncomingCall()

        assertFalse(tracker.endIfRinging("older offer"))
        assertEquals(CallStatus.Ringing, tracker.getActiveCall()?.status)
    }

    @Test
    fun `ended call stays ended when the session still reports a status`() {
        withIncomingCall()
        tracker.updateStatus(CallStatus.Ended)

        tracker.updateStatus(CallStatus.Connecting)

        assertEquals(CallStatus.Ended, tracker.getActiveCall()?.status)
    }

    private fun withIncomingCall() {
        tracker.initCall(ChatId.fromRawValue(ByteArray(32)), OFFER_ID, CallDirection.Incoming, initiatedWithVideo = false)
    }

    private companion object {
        const val OFFER_ID = "offer"
    }
}
