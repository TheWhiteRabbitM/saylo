package io.paritytech.polkadotapp.feature_chats_impl.domain.calls

import io.mockk.every
import io.mockk.mockk
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessage
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageOrigin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

private const val NOW = 1_000_000_000L
private const val MINUTE = 60_000L

class MissedCallsTest {
    @Test
    fun `a call that is still ringing is not missed`() {
        val call = message("call", NOW - MINUTE, mockk<ChatMessage.Content.DataChannelOffer>())

        assertFalse(call.isTooOldToRing(NOW))
        assertEquals(emptyList<ChatMessage>(), listOf(call).missedCalls(NOW))
    }

    @Test
    fun `a call that ended before it arrived is missed`() {
        val call = message("call", NOW - MINUTE, mockk<ChatMessage.Content.DataChannelOffer>())
        val closed = message("closed", NOW, ChatMessage.Content.DataChannelClosed("call"))

        assertEquals(listOf(call), listOf(call, closed).missedCalls(NOW))
    }

    @Test
    fun `an old call is missed even without a goodbye`() {
        val call = message("call", NOW - 10 * MINUTE, mockk<ChatMessage.Content.DataChannelOffer>())

        assertEquals(listOf(call), listOf(call).missedCalls(NOW))
    }

    private fun message(messageId: String, sentAt: Long, messageContent: ChatMessage.Content): ChatMessage = mockk {
        every { id } returns messageId
        every { timestamp } returns sentAt
        every { content } returns messageContent
        every { origin } returns mockk<ChatMessageOrigin.Contact>()
    }
}
