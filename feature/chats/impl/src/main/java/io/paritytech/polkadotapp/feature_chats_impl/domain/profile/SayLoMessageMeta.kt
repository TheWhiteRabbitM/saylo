package io.paritytech.polkadotapp.feature_chats_impl.domain.profile

import org.json.JSONObject

/**
 * Invisible key-value block appended to an ordinary text message, written only with zero-width
 * characters so clients without SayLo support render the text unchanged. Each payload byte becomes
 * four two-bit symbols between two [DELIMITER]s; the payload is a flat JSON object of strings.
 */
object SayLoMessageMeta {
    const val NICKNAME = "n"
    const val EXPIRES_IN_SECONDS = "e"
    const val VIEW_ONCE = "o"
    const val DELETED = "d"
    const val SENT_WITH_SAYLO = "s"
    const val FILE_NAME = "f"

    private const val DELIMITER = '\u2064'
    private val SYMBOLS = charArrayOf('\u200B', '\u200C', '\u2060', '\u2062')
    private const val MAX_PAYLOAD_BYTES = 256

    fun append(text: String, meta: Map<String, String>): String {
        if (meta.isEmpty()) return text
        return strip(text) + encode(meta)
    }

    fun encode(meta: Map<String, String>): String {
        val bytes = JSONObject(meta).toString().encodeToByteArray()
        val builder = StringBuilder(bytes.size * 4 + 2).append(DELIMITER)
        bytes.forEach { byte ->
            val value = byte.toInt() and 0xFF
            for (shift in intArrayOf(6, 4, 2, 0)) builder.append(SYMBOLS[(value shr shift) and 0b11])
        }
        return builder.append(DELIMITER).toString()
    }

    /** The block carried by [text], or null when there is none or it is malformed. */
    fun extract(text: String): Map<String, String>? {
        val range = blockRange(text) ?: return null
        val symbols = text.substring(range.first + 1, range.last)
        if (symbols.length % 4 != 0 || symbols.length / 4 > MAX_PAYLOAD_BYTES) return null

        val bytes = ByteArray(symbols.length / 4)
        for (index in bytes.indices) {
            var value = 0
            for (offset in 0 until 4) {
                val symbol = SYMBOLS.indexOf(symbols[index * 4 + offset])
                if (symbol < 0) return null
                value = (value shl 2) or symbol
            }
            bytes[index] = value.toByte()
        }
        return runCatching {
            val json = JSONObject(bytes.decodeToString(throwOnInvalidSequence = true))
            json.keys().asSequence().associateWith { json.get(it).toString() }
        }.getOrNull()
    }

    fun strip(text: String): String {
        val range = blockRange(text) ?: return text
        return text.removeRange(range.first, range.last + 1)
    }

    private fun blockRange(text: String): IntRange? {
        val end = text.lastIndexOf(DELIMITER)
        if (end <= 0) return null
        val start = text.lastIndexOf(DELIMITER, end - 1)
        if (start < 0) return null
        return start..end
    }
}
