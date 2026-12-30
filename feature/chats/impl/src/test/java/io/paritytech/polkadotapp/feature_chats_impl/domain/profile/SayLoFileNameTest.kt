package io.paritytech.polkadotapp.feature_chats_impl.domain.profile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SayLoFileNameTest {
    @Test
    fun `an ordinary name is kept`() {
        assertEquals("Contratto casa.pdf", SayLoFileName.forSending("Contratto casa.pdf"))
    }

    @Test
    fun `a long name is shortened and keeps its extension`() {
        val name = SayLoFileName.forSending("è".repeat(200) + ".docx")!!
        assertTrue(name.endsWith("….docx"))
        assertTrue(name.encodeToByteArray().size <= 90)
    }

    @Test
    fun `characters that change the writing direction are dropped`() {
        assertEquals("fattura.fdp.txt", SayLoFileName.forSending("fattura.\u202Efdp.txt"))
    }

    @Test
    fun `a name with nothing to show is no name`() {
        assertNull(SayLoFileName.forSending(" \u202E "))
    }

    @Test
    fun `the name travels in the message and comes back`() {
        val text = SayLoMessageMeta.append("", mapOf(SayLoMessageMeta.FILE_NAME to "note.txt"))
        assertEquals("note.txt", SayLoFileName.ofMessage(text))
        assertNull(SayLoFileName.ofMessage("hello"))
        assertNull(SayLoFileName.ofMessage(null))
    }
}
