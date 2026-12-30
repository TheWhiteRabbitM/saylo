package io.paritytech.polkadotapp.feature_chats_impl.domain.groups

import android.util.Base64
import io.paritytech.polkadotapp.feature_chats_api.domain.model.Attachment
import io.paritytech.polkadotapp.feature_chats_api.domain.model.SAYLO_GROUP_MARKER
import org.json.JSONArray
import org.json.JSONObject

/** Clients up to beta.6 ignore the types and fields they don't know. */
data class SayLoGroupEnvelope(
    val type: Type,
    val groupId: String,
    val name: String,
    val members: List<String>,
    val messageId: String?,
    val text: String?,
    /** The group's description, set by the owner. Absent from clients that don't know it; empty string clears it. */
    val description: String? = null,
    val options: List<String> = emptyList(),
    val replyTo: String? = null,
    val media: Attachment.Hosted? = null,
    /** Who may change the group, and the number of their last change. */
    val owner: String? = null,
    val revision: Long = 0,
    /** Members the sender can write to directly, or null from a client that can't pass messages on. */
    val reach: Set<String>? = null,
    val relayed: Relayed? = null,
    /** Tells apart the copies of a message that arrive through different members. */
    val uniqueId: String? = null,
) {
    /** A message on its way between two members who have no chat with each other. */
    data class Relayed(val author: String, val payload: String, val signature: String, val recipients: List<String>)

    enum class Type(val wire: String) {
        INVITE("invite"), JOIN("join"), MESSAGE("msg"), LEAVE("leave"),
        POLL("poll"), VOTE("vote"), REACT("react"), UNREACT("unreact"), EDIT("edit"), DELETE("delete"),
        MEDIA("media"), UPDATE("update"), RELAY("relay"),

        /** The owner dissolves the group: it is removed on every member's device. */
        DISSOLVE("dissolve"),

        /** Somebody with an invite link asks to be let in; the group id is the token of the link. */
        ASK("ask");

        companion object {
            fun fromWire(value: String): Type? = entries.firstOrNull { it.wire == value }
        }
    }

    fun toWireText(humanLine: String): String = wireTextOf(toPayload(), humanLine)

    fun toPayload(): String {
        val json = JSONObject()
            .put("v", 1)
            .put("t", type.wire)
            .put("g", groupId)
            .put("n", name)
            .put("m", JSONArray(members))
        if (messageId != null) json.put("i", messageId)
        if (text != null) json.put("x", text)
        if (description != null) json.put("d", description)
        if (options.isNotEmpty()) json.put("o", JSONArray(options))
        if (replyTo != null) json.put("r", replyTo)
        if (media != null) json.put("f", SayLoGroupMedia.encode(media))
        if (owner != null) json.put("a", owner)
        if (revision > 0) json.put("b", revision)
        if (reach != null) json.put("c", JSONArray(members.indices.filter { members[it] in reach }))
        if (uniqueId != null) json.put("u", uniqueId)
        if (relayed != null) {
            json.put(
                "y",
                JSONObject()
                    .put("a", relayed.author)
                    .put("p", relayed.payload)
                    .put("s", relayed.signature)
                    .put("to", JSONArray(relayed.recipients))
            )
        }
        return json.toString()
    }

    companion object {
        const val MAX_MEMBERS = 64
        private val GROUP_ID_REGEX = Regex("^[0-9a-f]{32}$")
        private val MEMBER_ID_REGEX = Regex("^0x[0-9a-f]{64}$")
        private const val MAX_OPTIONS = 10
        private const val MAX_NAME_LENGTH = 64
        private const val MAX_DESCRIPTION_LENGTH = 500
        private const val MAX_ID_LENGTH = 80

        fun wireTextOf(payload: String, humanLine: String): String {
            val encoded = Base64.encodeToString(payload.encodeToByteArray(), Base64.NO_WRAP)
            return "$humanLine\n$SAYLO_GROUP_MARKER$encoded"
        }

        fun parse(text: String): SayLoGroupEnvelope? {
            val start = text.indexOf(SAYLO_GROUP_MARKER)
            if (start < 0) return null
            val payload = text.substring(start + SAYLO_GROUP_MARKER.length).trim()
            return runCatching { Base64.decode(payload, Base64.NO_WRAP).decodeToString() }.getOrNull()?.let(::parsePayload)
        }

        fun parsePayload(payload: String): SayLoGroupEnvelope? = runCatching {
            val json = JSONObject(payload)

            val type = Type.fromWire(json.getString("t")) ?: return null
            val groupId = json.getString("g")
            if (!GROUP_ID_REGEX.matches(groupId)) return null

            val members = json.getJSONArray("m").strings().map { it.lowercase() }
            if (members.size > MAX_MEMBERS || !members.all(MEMBER_ID_REGEX::matches)) return null

            SayLoGroupEnvelope(
                type = type,
                groupId = groupId,
                name = json.optString("n").take(MAX_NAME_LENGTH),
                members = members,
                messageId = json.optString("i").takeIf { it.isNotEmpty() },
                text = if (json.has("x")) json.getString("x") else null,
                description = if (json.has("d")) json.getString("d").take(MAX_DESCRIPTION_LENGTH) else null,
                options = json.optJSONArray("o")?.strings().orEmpty().take(MAX_OPTIONS).map { it.take(80) },
                replyTo = json.optString("r").takeIf { it.isNotEmpty() }?.take(MAX_ID_LENGTH),
                media = json.optJSONObject("f")?.let(SayLoGroupMedia::decode),
                owner = json.optString("a").lowercase().takeIf(MEMBER_ID_REGEX::matches),
                revision = json.optLong("b"),
                reach = json.optJSONArray("c")?.let { array ->
                    (0 until array.length()).mapNotNull { members.getOrNull(array.getInt(it)) }.toSet()
                },
                relayed = json.optJSONObject("y")?.let { relayed ->
                    Relayed(
                        author = relayed.getString("a").lowercase(),
                        payload = relayed.getString("p"),
                        signature = relayed.getString("s"),
                        recipients = relayed.getJSONArray("to").strings().map { it.lowercase() }.filter(MEMBER_ID_REGEX::matches).take(MAX_MEMBERS),
                    )
                },
                uniqueId = json.optString("u").takeIf { it.isNotEmpty() }?.take(MAX_ID_LENGTH),
            )
        }.getOrNull()

        private fun JSONArray.strings(): List<String> = (0 until length()).map { getString(it) }
    }
}
