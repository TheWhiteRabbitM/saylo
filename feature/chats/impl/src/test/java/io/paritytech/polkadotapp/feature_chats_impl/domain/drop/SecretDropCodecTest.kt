package io.paritytech.polkadotapp.feature_chats_impl.domain.drop

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class SecretDropCodecTest {
    private val phrase = "abandon ability able about above absent"

    @Test
    fun `message survives sealing and opening with the same phrase`() {
        val keys = SecretDropCodec.deriveKeys(phrase)
        val sealed = keys.seal(SecretDropMessage("Ciao 🐦", 1_800_000_000))

        val opened = SecretDropCodec.deriveKeys(phrase).open(sealed)

        assertEquals("Ciao 🐦", opened?.text)
        assertEquals(1_800_000_000L, opened?.leftAtSeconds)
    }

    @Test
    fun `another phrase finds another place and opens nothing`() {
        val keys = SecretDropCodec.deriveKeys(phrase)
        val other = SecretDropCodec.deriveKeys("abandon ability able about above absorb")

        assertFalse(keys.topic.contentEquals(other.topic))
        assertNull(other.open(keys.seal(SecretDropMessage("x", 1))))
        assertNull(keys.open(ByteArray(5)))
    }

    @Test
    fun `sealed size does not depend on the text`() {
        val keys = SecretDropCodec.deriveKeys(phrase)

        val longest = "€".repeat(SECRET_DROP_MAX_CHARS)

        assertEquals(
            keys.seal(SecretDropMessage("a", 1)).size,
            keys.seal(SecretDropMessage(longest, 1)).size,
        )
    }

    @Test
    fun `phrase is forgiving about case and separators but not word count`() {
        assertEquals(phrase, SecretDropCodec.normalizePhrase("  Abandon, ability\nABLE about-above  absent. "))
        assertNull(SecretDropCodec.normalizePhrase("abandon ability able"))
        assertNull(SecretDropCodec.normalizePhrase("$phrase $phrase"))
        assertArrayEquals(
            SecretDropCodec.deriveKeys(phrase).topic,
            SecretDropCodec.deriveKeys(phrase).topic,
        )
    }
}
