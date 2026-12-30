package io.paritytech.polkadotapp.feature_chats_impl.domain.profile

import io.paritytech.polkadotapp.feature_chats_api.domain.model.SAYLO_GROUP_MARKER
import org.json.JSONObject
import java.util.Base64

private const val TYPE = "photo"
private const val MAX_TEXT_LENGTH = 8_000

/**
 * A profile photo in a message of its own. It is wrapped like a group message, because every SayLo hides those and
 * ignores the types it does not know. Other apps would show the text, so it only goes to contacts seen using SayLo.
 */
object SayLoPhotoMessage {
    /** An empty [photo] means that there is none anymore. */
    fun encode(photo: ByteArray): String {
        val payload = JSONObject().put("v", 1).put("t", TYPE).put("x", photo.toBase64()).toString()
        return "\n$SAYLO_GROUP_MARKER${payload.encodeToByteArray().toBase64()}"
    }

    fun parse(text: String): ByteArray? {
        val start = text.indexOf(SAYLO_GROUP_MARKER)
        if (start < 0 || text.length > MAX_TEXT_LENGTH) return null

        return runCatching {
            val payload = Base64.getDecoder().decode(text.substring(start + SAYLO_GROUP_MARKER.length).trim())
            val json = JSONObject(payload.decodeToString())
            if (json.getString("t") == TYPE) Base64.getDecoder().decode(json.getString("x")) else null
        }.getOrNull()
    }

    private fun ByteArray.toBase64(): String = Base64.getEncoder().encodeToString(this)
}
