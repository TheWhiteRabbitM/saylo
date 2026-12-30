package io.paritytech.polkadotapp.feature_chats_impl.domain.groups.invite

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.days

/** Somebody who opened the link of a group of ours and waits for an answer. */
data class SayLoJoinRequest(val groupId: String, val member: String)

/** A link we opened before having a chat with the group's owner: we ask as soon as there is one. */
data class SayLoPendingJoin(val link: SayLoGroupLink, val createdAt: Long)

/** A group somebody wants us in. Nobody hears from us until the user agrees. */
data class SayLoGroupInvite(
    val groupId: String,
    val inviter: String,
    val payload: String,
    /** What other members have told us in the meantime, by member. */
    val heard: Map<String, String>,
)

/** A group whose link we used: its invite needs no second yes. */
data class SayLoAskedGroup(val owner: String, val name: String)

data class SayLoGroupInvitesState(
    /** Active link token of each group. */
    val tokens: Map<String, String>,
    val requests: List<SayLoJoinRequest>,
    /** Turned down for as long as the same link is in use. */
    val declined: Set<SayLoJoinRequest>,
    val pending: List<SayLoPendingJoin>,
    val received: List<SayLoGroupInvite>,
    /** Groups we only heard of from their members: the user is asked once the owner invites us. */
    val introduced: List<SayLoGroupInvite>,
    /** Groups the user said no to. */
    val refused: List<String>,
    val asked: List<SayLoAskedGroup>,
)

/** Links and join requests, kept on this device only. */
@Singleton
class SayLoGroupInvites @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val prefs = context.getSharedPreferences("saylo_group_invites", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(load())

    fun observe(): StateFlow<SayLoGroupInvitesState> = state.asStateFlow()

    fun groupOf(token: String): String? = state.value.tokens.entries.firstOrNull { it.value == token }?.key

    fun tokenOf(groupId: String): String? = state.value.tokens[groupId]

    @Synchronized
    fun createToken(groupId: String): String {
        tokenOf(groupId)?.let { return it }
        val token = ByteArray(TOKEN_BYTES).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        write(state.value.copy(tokens = state.value.tokens + (groupId to token), declined = state.value.declined.outsideOf(groupId)))
        return token
    }

    /** Brings back the link of a group from a backup, unless there is a newer one. */
    @Synchronized
    fun restore(groupId: String, token: String, requests: List<String>, declined: List<String>) {
        if (tokenOf(groupId) != null) return
        write(
            state.value.copy(
                tokens = state.value.tokens + (groupId to token),
                requests = state.value.requests + requests.take(MAX_REQUESTS).map { SayLoJoinRequest(groupId, it) },
                declined = state.value.declined + declined.map { SayLoJoinRequest(groupId, it) },
            )
        )
    }

    @Synchronized
    fun removeToken(groupId: String) = write(
        state.value.copy(
            tokens = state.value.tokens - groupId,
            requests = state.value.requests.filterNot { it.groupId == groupId },
            declined = state.value.declined.outsideOf(groupId),
        )
    )

    /** False when it is not news, or there are already too many. */
    @Synchronized
    fun addRequest(request: SayLoJoinRequest): Boolean {
        val current = state.value
        val isKnown = request in current.requests || request in current.declined
        if (isKnown || current.requests.count { it.groupId == request.groupId } >= MAX_REQUESTS) return false
        write(current.copy(requests = current.requests + request))
        return true
    }

    @Synchronized
    fun removeRequest(request: SayLoJoinRequest) = write(state.value.copy(requests = state.value.requests - request))

    @Synchronized
    fun decline(request: SayLoJoinRequest) =
        write(state.value.copy(requests = state.value.requests - request, declined = state.value.declined + request))

    @Synchronized
    fun addPending(link: SayLoGroupLink) {
        val others = state.value.pending.filterNot { it.link.token == link.token }
        write(state.value.copy(pending = (others + SayLoPendingJoin(link, System.currentTimeMillis())).takeLast(MAX_PENDING)))
    }

    @Synchronized
    fun removePending(link: SayLoGroupLink) =
        write(state.value.copy(pending = state.value.pending.filterNot { it.link.token == link.token }))

    fun receivedFrom(groupId: String): SayLoGroupInvite? = state.value.received.firstOrNull { it.groupId == groupId }

    /** False when the user has already refused, or there are too many waiting. */
    @Synchronized
    fun addReceived(invite: SayLoGroupInvite): Boolean {
        val current = state.value
        val isFull = current.received.size >= MAX_RECEIVED || current.received.count { it.inviter == invite.inviter } >= MAX_RECEIVED_PER_CONTACT
        if (invite.groupId in current.refused || isFull) return false
        write(current.copy(received = current.received + invite))
        return true
    }

    fun introducedTo(groupId: String): SayLoGroupInvite? = state.value.introduced.firstOrNull { it.groupId == groupId }

    @Synchronized
    fun putIntroduced(invite: SayLoGroupInvite) {
        val (ofInviter, ofOthers) = state.value.introduced.filterNot { it.groupId == invite.groupId }.partition { it.inviter == invite.inviter }
        val kept = ofOthers + (ofInviter + invite).takeLast(MAX_RECEIVED_PER_CONTACT)
        write(state.value.copy(introduced = kept.takeLast(MAX_RECEIVED)))
    }

    @Synchronized
    fun removeIntroduced(groupId: String) = write(state.value.copy(introduced = state.value.introduced.filterNot { it.groupId == groupId }))

    @Synchronized
    fun updateReceived(invite: SayLoGroupInvite) =
        write(state.value.copy(received = state.value.received.map { if (it.groupId == invite.groupId) invite else it }))

    @Synchronized
    fun removeReceived(groupId: String) = write(state.value.copy(received = state.value.received.filterNot { it.groupId == groupId }))

    @Synchronized
    fun refuse(groupId: String) {
        removeReceived(groupId)
        removeIntroduced(groupId)
        write(state.value.copy(refused = (state.value.refused - groupId + groupId).takeLast(MAX_REFUSED)))
    }

    @Synchronized
    fun rememberAsked(group: SayLoAskedGroup) =
        write(state.value.copy(asked = (state.value.asked - group + group).takeLast(MAX_PENDING)))

    /** True once for every time we asked. */
    @Synchronized
    fun takeAsked(group: SayLoAskedGroup): Boolean {
        if (group !in state.value.asked) return false
        write(state.value.copy(asked = state.value.asked - group))
        return true
    }

    private fun Collection<SayLoJoinRequest>.outsideOf(groupId: String) = filterNot { it.groupId == groupId }.toSet()

    private fun write(updated: SayLoGroupInvitesState) {
        state.value = updated
        prefs.edit().putString(KEY, encode(updated)).apply()
    }

    private fun load(): SayLoGroupInvitesState = runCatching {
        val json = JSONObject(prefs.getString(KEY, "{}")!!)
        val tokens = json.optJSONObject("t") ?: JSONObject()
        val oldest = System.currentTimeMillis() - PENDING_LIFETIME.inWholeMilliseconds
        SayLoGroupInvitesState(
            tokens = tokens.keys().asSequence().associateWith { tokens.getString(it) },
            requests = json.requests("r"),
            declined = json.requests("d").toSet(),
            pending = json.rows("p").mapNotNull { row ->
                SayLoGroupLink.parse(row.getString(0))?.let { SayLoPendingJoin(it, row.getLong(1)) }
            }.filter { it.createdAt >= oldest },
            received = json.invites("i"),
            introduced = json.invites("h"),
            refused = json.rows("n").map { it.getString(0) },
            asked = json.rows("a").map { SayLoAskedGroup(it.getString(0), it.getString(1)) },
        )
    }.getOrDefault(
        SayLoGroupInvitesState(
            tokens = emptyMap(),
            requests = emptyList(),
            declined = emptySet(),
            pending = emptyList(),
            received = emptyList(),
            introduced = emptyList(),
            refused = emptyList(),
            asked = emptyList(),
        )
    )

    private fun encode(state: SayLoGroupInvitesState): String = JSONObject()
        .put("t", JSONObject().also { json -> state.tokens.forEach { (groupId, token) -> json.put(groupId, token) } })
        .put("r", state.requests.toJson())
        .put("d", state.declined.toJson())
        .put("p", JSONArray(state.pending.map { JSONArray(listOf(it.link.toAppUrl(), it.createdAt)) }))
        .put("i", state.received.invitesToJson())
        .put("h", state.introduced.invitesToJson())
        .put("n", JSONArray(state.refused.map { JSONArray(listOf(it)) }))
        .put("a", JSONArray(state.asked.map { JSONArray(listOf(it.owner, it.name)) }))
        .toString()

    private fun Collection<SayLoJoinRequest>.toJson() = JSONArray(map { JSONArray(listOf(it.groupId, it.member)) })

    private fun List<SayLoGroupInvite>.invitesToJson() =
        JSONArray(map { JSONArray(listOf(it.groupId, it.inviter, it.payload)).put(JSONObject(it.heard)) })

    private fun JSONObject.invites(key: String): List<SayLoGroupInvite> = rows(key).map { row ->
        val heard = row.getJSONObject(3)
        SayLoGroupInvite(row.getString(0), row.getString(1), row.getString(2), heard.keys().asSequence().associateWith(heard::getString))
    }

    private fun JSONObject.requests(key: String) = rows(key).map { SayLoJoinRequest(it.getString(0), it.getString(1)) }

    private fun JSONObject.rows(key: String): List<JSONArray> =
        optJSONArray(key)?.let { array -> (0 until array.length()).map(array::getJSONArray) }.orEmpty()

    private companion object {
        const val KEY = "invites"
        const val TOKEN_BYTES = 16
        const val MAX_REQUESTS = 50
        const val MAX_PENDING = 20
        const val MAX_RECEIVED = 30
        const val MAX_RECEIVED_PER_CONTACT = 5
        const val MAX_REFUSED = 200
        val PENDING_LIFETIME = 30.days
    }
}
