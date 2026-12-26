package io.paritytech.polkadotapp.feature_chats_impl.domain.lifecycle

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration.Companion.seconds

class ViewOnceInboxTest {
    private val inbox = ViewOnceInbox(mapOf("old" to "alice"))

    @Test
    fun `a message stays covered until it is opened`() {
        assertTrue(inbox.receive("new", "alice"))
        assertTrue(inbox.isCovered("new"))

        assertTrue(inbox.open("new", closesAt = 100))

        assertFalse(inbox.isCovered("new"))
        assertTrue(inbox.contains("new"))
    }

    @Test
    fun `opening again gives no extra time`() {
        inbox.open("old", closesAt = 100)

        assertFalse(inbox.open("old", closesAt = 500))
        assertEquals(mapOf("old" to 100L), inbox.opened())
    }

    @Test
    fun `receiving an open message again does not cover it`() {
        inbox.open("old", closesAt = 100)

        assertFalse(inbox.receive("old", "alice"))
        assertFalse(inbox.isCovered("old"))
    }

    @Test
    fun `leaving a chat closes only what was opened there`() {
        inbox.receive("unopened", "alice")
        inbox.receive("elsewhere", "bob")
        inbox.open("old", closesAt = 100)
        inbox.open("elsewhere", closesAt = 100)

        assertEquals(listOf("old"), inbox.openedIn("alice"))
    }

    @Test
    fun `an unknown message cannot be opened`() {
        assertFalse(inbox.open("ordinary", closesAt = 100))
        assertFalse(inbox.isCovered("ordinary"))
    }

    @Test
    fun `a removed message leaves nothing behind`() {
        inbox.open("old", closesAt = 100)
        inbox.remove(listOf("old"))

        assertFalse(inbox.contains("old"))
        assertTrue(inbox.opened().isEmpty())
        assertTrue(inbox.received().isEmpty())
    }

    @Test
    fun `longer texts stay longer, up to a minute`() {
        assertEquals(10.seconds, ViewOnceInbox.visibleFor(0))
        assertEquals(20.seconds, ViewOnceInbox.visibleFor(150))
        assertEquals(60.seconds, ViewOnceInbox.visibleFor(5_000))
    }
}
