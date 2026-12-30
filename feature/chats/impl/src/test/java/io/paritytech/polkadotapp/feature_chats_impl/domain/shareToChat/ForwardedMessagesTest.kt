package io.paritytech.polkadotapp.feature_chats_impl.domain.shareToChat

import io.paritytech.polkadotapp.feature_chats_impl.domain.models.ShareSessionId
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class ForwardedMessagesTest {
    private val messages = ForwardedMessages()
    private val forwarded = ForwardedMessage(text = "ciao", uri = null, mimeType = null, fileName = null)

    @Test
    fun `a message is found only by its own session`() {
        messages.put(forwarded)

        assertSame(forwarded, messages.get(forwarded.sessionId))
        assertNull(messages.get(ShareSessionId.new()))
    }

    @Test
    fun `a message is gone once its session ends`() {
        messages.put(forwarded)
        messages.remove(ShareSessionId.new())
        assertSame(forwarded, messages.get(forwarded.sessionId))

        messages.remove(forwarded.sessionId)
        assertNull(messages.get(forwarded.sessionId))
    }
}
