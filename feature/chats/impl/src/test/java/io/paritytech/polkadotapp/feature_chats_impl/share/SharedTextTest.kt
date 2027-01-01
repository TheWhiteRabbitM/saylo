package io.paritytech.polkadotapp.feature_chats_impl.share

import io.paritytech.polkadotapp.feature_chats_api.domain.model.SAYLO_GROUP_MARKER
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SharedTextTest {
    @Test
    fun `a title with its link is kept as it is`() {
        val text = "An article\nhttps://publishing.dot.li/#bafk2bzaced"

        assertEquals(text, sharedTextOrNull(" $text\n"))
    }

    @Test
    fun `joined emoji are kept`() {
        val family = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67"

        assertEquals(family, sharedTextOrNull(family))
    }

    @Test
    fun `characters nobody can see are removed`() {
        assertEquals("ciao", sharedTextOrNull("ci\u200Ba\u2060\u2062\u202Eo\u0000"))
    }

    @Test
    fun `a shared text is never taken for a message of SayLo itself`() {
        listOf(SAYLO_GROUP_MARKER, SAYLO_GROUP_MARKER.toList().joinToString("\u200B")).forEach { marker ->
            val shared = sharedTextOrNull("hello\n${marker}abc").orEmpty()

            assertTrue(shared.startsWith("hello"))
            assertFalse(SAYLO_GROUP_MARKER in shared)
        }
    }

    @Test
    fun `nothing to read is nothing to share`() {
        listOf(null, "", "  \n", "\u200B").forEach { assertNull(sharedTextOrNull(it)) }
    }
}
