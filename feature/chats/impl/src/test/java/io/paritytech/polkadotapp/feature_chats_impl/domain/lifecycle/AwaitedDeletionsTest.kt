package io.paritytech.polkadotapp.feature_chats_impl.domain.lifecycle

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private const val CHAT = "0xchat"

class AwaitedDeletionsTest {
    private val awaited = AwaitedDeletions(emptyList())

    @Test
    fun `a deletion waits for that message of that author in that chat only`() {
        awaited.add(CHAT, "message", "alice")

        assertTrue(awaited.contains(CHAT, "message", "alice"))
        assertFalse(awaited.contains(CHAT, "message", "bob"))
        assertFalse(awaited.contains("0xother", "message", "alice"))
    }

    @Test
    fun `an author with many deletions loses their oldest and nobody else's`() {
        awaited.add(CHAT, "of bob", "bob")
        repeat(AwaitedDeletions.MAX_PER_AUTHOR + 1) { awaited.add(CHAT, "message $it", "alice") }

        assertTrue(awaited.contains(CHAT, "of bob", "bob"))
        assertFalse(awaited.contains(CHAT, "message 0", "alice"))
        assertTrue(awaited.contains(CHAT, "message 1", "alice"))
    }

    @Test
    fun `when there are too many in all, whoever has most makes room`() {
        awaited.add(CHAT, "of bob", "bob")
        repeat(AwaitedDeletions.MAX_TOTAL / AwaitedDeletions.MAX_PER_AUTHOR + 1) { author ->
            repeat(AwaitedDeletions.MAX_PER_AUTHOR) { awaited.add(CHAT, "message $it", "author $author") }
        }

        assertEquals(AwaitedDeletions.MAX_TOTAL, awaited.stored().size)
        assertTrue(awaited.contains(CHAT, "of bob", "bob"))
    }

    @Test
    fun `what was stored is read back`() {
        awaited.add(CHAT, "message", "alice")

        assertTrue(AwaitedDeletions(awaited.stored()).contains(CHAT, "message", "alice"))
    }
}
