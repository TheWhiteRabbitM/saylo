package io.paritytech.polkadotapp.feature_chats_impl.domain.groups

import android.util.Base64
import io.paritytech.polkadotapp.feature_chats_api.domain.model.SAYLO_GROUP_MARKER
import org.json.JSONArray
import org.json.JSONObject

class SayLoGroupEnvelope(
    val type: Type,
    val groupId: String,
    val name: String,
    val members: List<String>,
    val messageId: String?,
    val text: String?,
    val options: List<String> = emptyList(),
    val replyTo: String? = null,
) {
    enum class Type(val wire: String) {
        INVITE("invite"), JOIN("join"), MESSAGE("msg"), LEAVE("leave"),
        POLL("poll"), VOTE("vote"), REACT("react"), UNREACT("unreact"), EDIT("edit"), DELETE("delete");

        companion object {
            fun fromWire(value: String): Type? = entries.firstOrNull { it.wire == value }
        }
    }

    fun toWireText(humanLine: String): String {
        val json = JSONObject()
            .put("v", 1)
            .put("t", type.wire)
            .put("g", groupId)
            .put("n", name)
            .put("m", JSONArray(members))
        if (messageId != null) json.put("i", messageId)
        if (text != null) json.put("x", text)
        if (options.isNotEmpty()) json.put("o", JSONArray(options))
        if (replyTo != null) json.put("r", replyTo)

        val payload = Base64.encodeToString(json.toString().encodeToByteArray(), Base64.NO_WRAP)
        return "$humanLine\n$SAYLO_GROUP_MARKER$payload"
    }

    companion object {
        private val GROUP_ID_REGEX = Regex("^[0-9a-f]{32}$")
        private const val MAX_MEMBERS = 64
        private const val MAX_OPTIONS = 10

        fun parse(text: String): SayLoGroupEnvelope? = runCatching {
            val start = text.indexOf(SAYLO_GROUP_MARKER)
            if (start < 0) return null
            val payload = text.substring(start + SAYLO_GROUP_MARKER.length).trim()
            val json = JSONObject(Base64.decode(payload, Base64.NO_WRAP).decodeToString())

            val type = Type.fromWire(json.getString("t")) ?: return null
            val groupId = json.getString("g")
            if (!GROUP_ID_REGEX.matches(groupId)) return null

            val membersJson = json.getJSONArray("m")
            if (membersJson.length() > MAX_MEMBERS) return null
            val members = (0 until membersJson.length()).map { membersJson.getString(it).lowercase() }

            SayLoGroupEnvelope(
                type = type,
                groupId = groupId,
                name = json.optString("n").take(64),
                members = members,
                messageId = json.optString("i").takeIf { it.isNotEmpty() },
                text = if (json.has("x")) json.getString("x") else null,
                options = json.optJSONArray("o")?.let { array ->
                    (0 until minOf(array.length(), MAX_OPTIONS)).map { array.getString(it).take(80) }
                }.orEmpty(),
                replyTo = json.optString("r").takeIf { it.isNotEmpty() }?.take(80),
            )
        }.getOrNull()
    }
}
