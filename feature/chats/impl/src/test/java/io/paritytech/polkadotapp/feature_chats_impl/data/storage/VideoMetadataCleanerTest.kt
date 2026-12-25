package io.paritytech.polkadotapp.feature_chats_impl.data.storage

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.nio.ByteBuffer

class VideoMetadataCleanerTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val sound = "sound and picture +45.4642+009.1900/".encodeToByteArray()

    @Test
    fun `blanks the place wherever a camera may write it`() {
        val place = box("udta", box("xyz ", PLACE.encodeToByteArray()))
        val video = box("ftyp", "isom".encodeToByteArray()) +
            box("moov", box("mvhd", header(DATE)) + place + box("trak", box("tkhd", header(DATE)) + place) + box("meta", PLACE.encodeToByteArray())) +
            box("uuid", PLACE.encodeToByteArray()) +
            box("mdat", "frames".encodeToByteArray())

        val cleaned = clean(video)

        assertEquals(video.size, cleaned.size)
        assertFalse(cleaned.contains(PLACE.encodeToByteArray()))
        assertFalse(cleaned.contains(intBytes(DATE)))
        assertTrue(cleaned.contains("frames".encodeToByteArray()))
    }

    @Test
    fun `keeps durations, sound and picture where they were`() {
        val duration = intBytes(123_456)
        val video = box("ftyp", "isom".encodeToByteArray()) + box("mdat", sound) + box("moov", box("mvhd", header(DATE) + duration))

        val cleaned = clean(video)

        assertEquals(video.indexOf(sound), cleaned.indexOf(sound))
        assertEquals(video.indexOf(duration), cleaned.indexOf(duration))
    }

    @Test
    fun `drops a track of positions but not the picture track`() {
        val positions = box("trak", box("mdia", handler("meta") + box("minf", "positions".encodeToByteArray())))
        val picture = box("trak", box("mdia", handler("vide") + box("minf", "picture".encodeToByteArray())))

        val cleaned = clean(box("ftyp", "isom".encodeToByteArray()) + box("moov", positions + picture))

        assertFalse(cleaned.contains("positions".encodeToByteArray()))
        assertTrue(cleaned.contains("picture".encodeToByteArray()))
    }

    @Test
    fun `reads boxes with long sizes`() {
        val content = "frames".encodeToByteArray()
        val long = intBytes(1) + "mdat".encodeToByteArray() + ByteBuffer.allocate(8).putLong(16L + content.size).array() + content
        val video = box("ftyp", "isom".encodeToByteArray()) + long + box("moov", box("udta", PLACE.encodeToByteArray()))

        assertFalse(clean(video).contains(PLACE.encodeToByteArray()))
    }

    @Test
    fun `refuses a damaged video instead of letting it through`() {
        val damaged = box("ftyp", "isom".encodeToByteArray()) + intBytes(5000) + "moov".encodeToByteArray() + PLACE.encodeToByteArray()

        assertThrows(IOException::class.java) { clean(damaged) }
    }

    @Test
    fun `leaves other formats alone`() {
        val webm = byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte()) + sound

        assertArrayEquals(webm, clean(webm))
    }

    private fun clean(bytes: ByteArray): ByteArray {
        val file = folder.newFile().apply { writeBytes(bytes) }
        VideoMetadataCleaner().clean(file)
        return file.readBytes()
    }

    private fun box(type: String, content: ByteArray) = intBytes(8 + content.size) + type.encodeToByteArray() + content

    private fun header(date: Int) = intBytes(0) + intBytes(date) + intBytes(date)

    private fun handler(type: String) = box("hdlr", intBytes(0) + intBytes(0) + type.encodeToByteArray())

    private fun intBytes(value: Int) = ByteBuffer.allocate(4).putInt(value).array()

    private fun ByteArray.indexOf(part: ByteArray): Int =
        (0..size - part.size).firstOrNull { start -> part.indices.all { this[start + it] == part[it] } } ?: -1

    private fun ByteArray.contains(part: ByteArray) = indexOf(part) >= 0

    private companion object {
        const val PLACE = "+45.4642+009.1900/"
        const val DATE = 0x5E2A1B3C
    }
}
