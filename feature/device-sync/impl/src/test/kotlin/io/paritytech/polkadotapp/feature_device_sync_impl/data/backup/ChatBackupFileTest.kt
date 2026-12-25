package io.paritytech.polkadotapp.feature_device_sync_impl.data.backup

import io.paritytech.polkadotapp.feature_device_sync_api.domain.backup.ChatBackupException
import io.paritytech.polkadotapp.feature_device_sync_api.domain.backup.ChatBackupException.Reason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayOutputStream

private const val PASSWORD = "correct horse"
private const val PREAMBLE_BYTES = 8 + 1 + 16

class ChatBackupFileTest {
    private val payloads = listOf("header", "first secret message", "second secret message")

    @Test
    fun `records come back in order`() {
        assertEquals(payloads, readAll(backup(), PASSWORD))
    }

    @Test
    fun `nothing readable is left in the file`() {
        assertFalse(backup().decodeToString().contains("secret"))
    }

    @Test
    fun `same password composed differently opens the file`() {
        assertEquals(payloads, readAll(backup("perch\u00E9 no, dai"), "perche\u0301 no, dai"))
    }

    @Test
    fun `wrong password is reported`() = assertFails(Reason.WRONG_PASSWORD, backup(), "wrong password")

    @Test
    fun `other files are not backups`() {
        assertFails(Reason.NOT_A_BACKUP, "just a text file, long enough to hold a preamble".encodeToByteArray())
        assertFails(Reason.NOT_A_BACKUP, ByteArray(0))
    }

    @Test
    fun `newer format is reported`() = assertFails(Reason.NEWER_VERSION, backup().also { it[8] = 2 })

    @Test
    fun `cut file is damaged wherever it is cut`() {
        val file = backup()
        val afterEachRecord = recordRanges(file).map { it.last + 1 }.dropLast(1)

        (afterEachRecord + (file.size - 1)).forEach { assertFails(Reason.DAMAGED, file.copyOf(it)) }
    }

    @Test
    fun `changed byte is damage`() = assertFails(Reason.DAMAGED, backup().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() })

    @Test
    fun `swapped records are damage`() {
        val file = backup()
        val records = recordRanges(file).map { file.sliceArray(it) }
        val swapped = listOf(records[0], records[2], records[1], records[3]).fold(file.copyOf(PREAMBLE_BYTES)) { all, record -> all + record }

        assertFails(Reason.DAMAGED, swapped)
    }

    @Test
    fun `bytes after the end are damage`() = assertFails(Reason.DAMAGED, backup() + 1)

    private fun backup(password: String = PASSWORD): ByteArray {
        val output = ByteArrayOutputStream()
        val writer = ChatBackupWriter(output, password)
        payloads.forEachIndexed { index, payload ->
            writer.write(if (index == 0) ChatBackupRecordType.HEADER else ChatBackupRecordType.SYNC, payload.encodeToByteArray())
        }
        writer.finish()
        return output.toByteArray()
    }

    private fun readAll(file: ByteArray, password: String): List<String> {
        val reader = ChatBackupReader(file.inputStream(), password)
        return generateSequence { reader.next() }.map { it.payload.decodeToString() }.toList()
    }

    private fun assertFails(reason: Reason, file: ByteArray, password: String = PASSWORD) {
        val error = assertThrows(ChatBackupException::class.java) { readAll(file, password) }
        assertEquals(reason, error.reason)
    }

    private fun recordRanges(file: ByteArray): List<IntRange> = buildList {
        var start = PREAMBLE_BYTES
        while (start < file.size) {
            val size = java.nio.ByteBuffer.wrap(file, start, Int.SIZE_BYTES).getInt()
            val end = start + Int.SIZE_BYTES + size
            add(start until end)
            start = end
        }
    }
}
