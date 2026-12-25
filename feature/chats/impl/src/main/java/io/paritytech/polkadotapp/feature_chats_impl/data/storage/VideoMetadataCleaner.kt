package io.paritytech.polkadotapp.feature_chats_impl.data.storage

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import javax.inject.Inject

/**
 * Blanks the place, date, phone model and other notes a camera writes into MP4 and MOV files. Boxes are
 * overwritten where they are and never removed, so the sound and picture offsets stay valid.
 */
class VideoMetadataCleaner @Inject constructor() {
    fun clean(video: File) {
        RandomAccessFile(video, "rw").use { file ->
            if (file.isIsoMedia()) file.cleanBoxes(start = 0, end = file.length())
        }
    }

    private fun RandomAccessFile.isIsoMedia(): Boolean = length() >= HEADER_SIZE && boxTypeAt(0) in FIRST_BOXES

    private fun RandomAccessFile.cleanBoxes(start: Long, end: Long) {
        var position = start
        while (position + HEADER_SIZE <= end) {
            val box = readBox(position, end)
            when {
                box.type in NOTES || (box.type == "trak" && isNotesTrack(box)) -> blank(box)
                box.type in CONTAINERS -> cleanBoxes(box.contentStart, box.end)
                box.type in DATED -> blankDates(box)
            }
            position = box.end
        }
    }

    private fun RandomAccessFile.readBox(position: Long, parentEnd: Long): Box {
        seek(position)
        val shortSize = readInt().toLong() and 0xFFFFFFFFL
        val type = readType()
        val contentStart = if (shortSize == LONG_SIZE_MARKER) position + HEADER_SIZE + Long.SIZE_BYTES else position + HEADER_SIZE
        val end = when (shortSize) {
            TO_THE_END_MARKER -> parentEnd
            LONG_SIZE_MARKER -> position + readLong()
            else -> position + shortSize
        }
        if (end !in contentStart..parentEnd) throw IOException("Damaged video: box $type at $position")
        return Box(position, type, contentStart, end)
    }

    /** Some phones record their position or motion as a track of its own. */
    private fun RandomAccessFile.isNotesTrack(track: Box): Boolean {
        val media = findBox("mdia", track.contentStart, track.end) ?: return false
        val handler = findBox("hdlr", media.contentStart, media.end) ?: return false
        if (handler.end - handler.contentStart < HANDLER_TYPE_OFFSET + TYPE_SIZE) return false

        seek(handler.contentStart + HANDLER_TYPE_OFFSET)
        return readType() == "meta"
    }

    private fun RandomAccessFile.findBox(type: String, start: Long, end: Long): Box? {
        var position = start
        while (position + HEADER_SIZE <= end) {
            val box = readBox(position, end)
            if (box.type == type) return box
            position = box.end
        }
        return null
    }

    private fun RandomAccessFile.blank(box: Box) {
        seek(box.start + TYPE_SIZE)
        write(UNUSED.toByteArray(Charsets.ISO_8859_1))
        fillWithZeros(box.contentStart, box.end)
    }

    private fun RandomAccessFile.blankDates(box: Box) {
        seek(box.contentStart)
        val dateSize = if (read() == 1) Long.SIZE_BYTES else Int.SIZE_BYTES
        val datesStart = box.contentStart + VERSION_AND_FLAGS_SIZE
        fillWithZeros(datesStart, minOf(datesStart + 2 * dateSize, box.end))
    }

    private fun RandomAccessFile.fillWithZeros(start: Long, end: Long) {
        val zeros = ByteArray(ZEROS_AT_ONCE)
        seek(start)
        var left = end - start
        while (left > 0) {
            val count = minOf(left, zeros.size.toLong()).toInt()
            write(zeros, 0, count)
            left -= count
        }
    }

    private fun RandomAccessFile.boxTypeAt(position: Long): String {
        seek(position + TYPE_SIZE)
        return readType()
    }

    private fun RandomAccessFile.readType(): String = ByteArray(TYPE_SIZE).also(::readFully).toString(Charsets.ISO_8859_1)

    private class Box(val start: Long, val type: String, val contentStart: Long, val end: Long)

    private companion object {
        const val TYPE_SIZE = 4
        const val HEADER_SIZE = 8
        const val VERSION_AND_FLAGS_SIZE = 4
        const val HANDLER_TYPE_OFFSET = 8
        const val TO_THE_END_MARKER = 0L
        const val LONG_SIZE_MARKER = 1L
        const val ZEROS_AT_ONCE = 8192
        const val UNUSED = "free"

        val FIRST_BOXES = setOf("ftyp", "moov", "mdat", "free", "skip", "wide", "pnot")
        val CONTAINERS = setOf("moov", "trak", "mdia", "moof", "traf")
        val DATED = setOf("mvhd", "tkhd", "mdhd")

        // "sefd" is where Samsung keeps its own notes, "uuid" where editors keep XMP.
        val NOTES = setOf("udta", "meta", "uuid", "sefd")
    }
}
