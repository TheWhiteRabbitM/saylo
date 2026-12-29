package io.paritytech.polkadotapp.feature_chats_impl.domain.groups.invite

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SayLoGroupLinkTest {
    private val link = SayLoGroupLink(owner = "0x" + "a1".repeat(32), token = "0f".repeat(16), groupName = "Città & amici 🐇")

    @Test
    fun `a link reads back the same from the web and from the app address`() {
        assertEquals(link, SayLoGroupLink.parse(link.toWebUrl()))
        assertEquals(link, SayLoGroupLink.parse(link.toAppUrl()))
    }

    @Test
    fun `everything is in the fragment, which the browser keeps to itself`() {
        assertEquals("https://thewhiterabbitm.github.io/saylo/join/", link.toWebUrl().substringBefore('#'))
    }

    @Test
    fun `other sites and broken links are refused`() {
        val payload = link.toWebUrl().substringAfter('#')

        assertNull(SayLoGroupLink.parse("https://example.com/saylo/join/#$payload"))
        assertNull(SayLoGroupLink.parse("https://thewhiterabbitm.github.io/saylo/#$payload"))
        assertNull(SayLoGroupLink.parse(link.toWebUrl().dropLast(1) + "!"))
        assertNull(SayLoGroupLink.parse("https://thewhiterabbitm.github.io/saylo/join/"))
        assertNull(SayLoGroupLink.parse(link.copy(groupName = "\n").toWebUrl()))
    }

    @Test
    fun `a long name is cut and line breaks are dropped`() {
        val parsed = SayLoGroupLink.parse(link.copy(groupName = "a\nb" + "c".repeat(200)).toWebUrl())!!

        assertEquals(64, parsed.groupName.length)
        assertEquals("abc", parsed.groupName.take(3))
    }
}
