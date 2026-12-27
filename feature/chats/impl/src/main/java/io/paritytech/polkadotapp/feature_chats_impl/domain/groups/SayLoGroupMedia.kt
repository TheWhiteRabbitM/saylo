package io.paritytech.polkadotapp.feature_chats_impl.domain.groups

import io.paritytech.polkadotapp.common.domain.model.hexToDataByteArray
import io.paritytech.polkadotapp.common.utils.InformationSize.Companion.bytes
import io.paritytech.polkadotapp.feature_chats_api.domain.model.Attachment
import io.paritytech.polkadotapp.feature_chats_api.domain.model.HopTicket
import org.json.JSONObject

/** A photo, voice message or file of a group: uploaded once, and every member gets the key to it. */
internal object SayLoGroupMedia {
    private const val MAX_NAME_LENGTH = 200

    fun encode(attachment: Attachment.Hosted): JSONObject {
        val json = JSONObject()
            .put("id", attachment.identifier.toString())
            .put("k", attachment.ticket.value.toString())
            .put("u", attachment.nodeUrl)
            .put("mt", attachment.meta.mimeType)
            .put("s", attachment.meta.size.inWholeBytes)

        when (val meta = attachment.meta) {
            is Attachment.Meta.Image -> json.put("t", "image").put("w", meta.width).put("h", meta.height).put("b", meta.blurHash)
            is Attachment.Meta.Video -> json.put("t", "video").put("d", meta.duration).put("b", meta.blurHash)
            is Attachment.Meta.General -> json.put("t", "file").put("n", meta.fileName)
        }
        return json
    }

    fun decode(json: JSONObject): Attachment.Hosted {
        val mimeType = json.getString("mt")
        val size = json.getLong("s").coerceAtLeast(0).bytes
        val blurHash = json.optString("b").takeIf { it.isNotEmpty() }
        val meta = when (json.getString("t")) {
            "image" -> Attachment.Meta.Image(
                width = json.getInt("w"),
                height = json.getInt("h"),
                blurHash = blurHash,
                mimeType = mimeType,
                size = size,
            )

            "video" -> Attachment.Meta.Video(duration = json.getLong("d"), blurHash = blurHash, mimeType = mimeType, size = size)

            else -> Attachment.Meta.General(
                fileName = json.getString("n").substringAfterLast('/').take(MAX_NAME_LENGTH),
                mimeType = mimeType,
                size = size,
            )
        }

        return Attachment.Hosted(
            uri = null,
            identifier = json.getString("id").hexToDataByteArray(),
            ticket = HopTicket(json.getString("k").hexToDataByteArray()),
            nodeUrl = json.getString("u"),
            meta = meta,
        )
    }
}
