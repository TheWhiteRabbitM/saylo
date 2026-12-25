package io.paritytech.polkadotapp.database.encryption

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class DatabaseEncryptionTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val database by lazy { File(folder.root, "app.db") }
    private val keys = FakeKeys()
    private val cipher = FakeCipher()
    private val encryption by lazy { DatabaseEncryption(database, keys, cipher) }

    @Test
    fun `a new database starts with a new key`() {
        assertArrayEquals(NEW_KEY, encryption.unlock())
        assertFalse(database.exists())
    }

    @Test
    fun `an old readable database is replaced by its encrypted copy`() {
        database.writeText(READABLE)
        sibling("-shm").writeText("old")

        assertArrayEquals(NEW_KEY, encryption.unlock())

        assertEquals(ENCRYPTED, database.readText())
        assertEquals(listOf("app.db"), folder.root.list()?.toList())
    }

    @Test
    fun `the second start opens the encrypted database with the same key`() {
        database.writeText(READABLE)
        encryption.unlock()

        assertArrayEquals(NEW_KEY, encryption.unlock())
        assertEquals(1, keys.created)
        assertEquals(1, cipher.exports)
    }

    @Test
    fun `a copy that fails leaves the messages readable and usable`() {
        database.writeText(READABLE)
        cipher.failExport = true

        assertEquals(0, encryption.unlock().size)
        assertEquals(READABLE, database.readText())
        assertFalse(sibling(".encrypting").exists())
    }

    @Test
    fun `a copy that does not open never replaces the messages`() {
        database.writeText(READABLE)
        cipher.opens = false

        assertEquals(0, encryption.unlock().size)
        assertEquals(READABLE, database.readText())
    }

    @Test
    fun `messages still waiting in the side file stop the replacement`() {
        database.writeText(READABLE)
        sibling("-wal").writeText("new messages")

        assertEquals(0, encryption.unlock().size)
        assertEquals(READABLE, database.readText())
        assertTrue(sibling("-wal").exists())
    }

    @Test
    fun `a copy left by a crash is thrown away`() {
        database.writeText(READABLE)
        sibling(".encrypting").writeText("half")

        encryption.unlock()

        assertEquals(ENCRYPTED, database.readText())
    }

    @Test
    fun `an encrypted database without a working key is reported and kept`() {
        database.writeText(ENCRYPTED)
        assertThrows(IllegalStateException::class.java) { encryption.unlock() }

        keys.stored = NEW_KEY
        cipher.opens = false
        assertThrows(IllegalStateException::class.java) { encryption.unlock() }

        assertEquals(ENCRYPTED, database.readText())
        assertEquals(0, keys.created)
    }

    private fun sibling(suffix: String) = File(folder.root, "app.db$suffix")

    private class FakeKeys : DatabaseKeys {
        var stored: ByteArray? = null
        var created = 0

        override fun find() = stored

        override fun create(): ByteArray {
            created++
            return NEW_KEY.also { stored = it }
        }
    }

    private class FakeCipher : DatabaseCipher {
        var failExport = false
        var opens = true
        var exports = 0

        override fun export(plain: File, target: File, key: ByteArray) {
            exports++
            target.appendText(if (failExport) "half" else ENCRYPTED)
            if (failExport) throw IOException("disk full")
        }

        override fun canOpen(database: File, key: ByteArray) = opens && database.readText() == ENCRYPTED
    }

    private companion object {
        const val READABLE = "SQLite format 3\u0000 messages"
        const val ENCRYPTED = "unreadable bytes of messages"
        val NEW_KEY = "key".toByteArray()
    }
}
