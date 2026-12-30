package io.paritytech.polkadotapp.feature_chats_impl.domain.sessions

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IncomingMessageRetriesTest {
    private val retries = IncomingMessageRetries()

    @Test
    fun `the third attempt is the last one`() {
        assertFalse(retries.isLastAttempt("message"))
        assertFalse(retries.isLastAttempt("message"))
        assertTrue(retries.isLastAttempt("message"))
    }

    @Test
    fun `attempts are counted for each message`() {
        repeat(2) { retries.isLastAttempt("message") }

        assertFalse(retries.isLastAttempt("other"))
    }

    @Test
    fun `a handled message starts over`() {
        repeat(2) { retries.isLastAttempt("message") }
        retries.forgetAttempts("message")

        assertFalse(retries.isLastAttempt("message"))
    }

    @Test
    fun `a message is waiting to be notified until it was`() {
        retries.awaitNotice(listOf("message"))
        assertTrue(retries.isAwaitingNotice("message"))

        retries.forgetNotice("message")
        assertFalse(retries.isAwaitingNotice("message"))
    }
}
