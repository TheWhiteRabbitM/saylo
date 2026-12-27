package io.paritytech.polkadotapp.feature_chats_impl.domain.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SayLoUpdateTest {
    private val file = """{"code":106,"name":"0.1.0-beta.7","notes":{"en":"Better groups","it":"Gruppi migliori"},"url":"https://evil.example"}"""

    @Test
    fun `reads the notes in the language of the phone and falls back to English`() {
        assertEquals("Gruppi migliori", SayLoUpdate.parse(file, "it")?.notes)
        assertEquals("Better groups", SayLoUpdate.parse(file, "pt")?.notes)
    }

    @Test
    fun `the download always leads to our own releases`() {
        assertEquals("https://github.com/TheWhiteRabbitM/saylo/releases/tag/v0.1.0-beta.7", SayLoUpdate.parse(file, "en")?.downloadUrl)
    }

    @Test
    fun `ignores what is not a version`() {
        assertNull(SayLoUpdate.parse("<html>Not found</html>", "en"))
        assertNull(SayLoUpdate.parse("""{"code":106,"name":"../../other/app"}""", "en"))
        assertNull(SayLoUpdate.parse("""{"name":"0.1.0"}""", "en"))
    }

    @Test
    fun `notes are optional`() {
        assertEquals("", SayLoUpdate.parse("""{"code":106,"name":"0.1.0"}""", "en")?.notes)
    }
}
