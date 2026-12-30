package io.paritytech.polkadotapp.feature_chats_impl.domain.groups

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SayLoGroupStore @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val prefs = context.getSharedPreferences("saylo_groups", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(load())
    private val receivedIds = LinkedHashSet(prefs.getString(KEY_RECEIVED, "")!!.split(',').filter { it.isNotEmpty() })

    fun observe(): StateFlow<Map<String, SayLoGroup>> = state.asStateFlow()

    fun get(groupId: String): SayLoGroup? = state.value[groupId]

    @Synchronized
    fun put(group: SayLoGroup) {
        state.update { it + (group.groupId to group) }
        prefs.edit().putString(KEY, encode(state.value.values)).apply()
    }

    /** Whether a message that travelled through other members was already handled. */
    @Synchronized
    fun wasReceived(author: String, uniqueId: String): Boolean = receivedKey(author, uniqueId) in receivedIds

    @Synchronized
    fun markReceived(author: String, uniqueId: String) {
        if (!receivedIds.add(receivedKey(author, uniqueId))) return
        while (receivedIds.size > MAX_RECEIVED) receivedIds.remove(receivedIds.first())
        prefs.edit().putString(KEY_RECEIVED, receivedIds.joinToString(",")).apply()
    }

    // The author chooses the id, so it only counts for them, and must not look like several.
    private fun receivedKey(author: String, uniqueId: String) = "$author:${uniqueId.replace(',', '_')}"

    private fun load(): Map<String, SayLoGroup> = runCatching {
        val array = JSONArray(prefs.getString(KEY, "[]"))
        (0 until array.length()).map { decode(array.getJSONObject(it)) }.associateBy { it.groupId }
    }.getOrDefault(emptyMap())

    private fun encode(groups: Collection<SayLoGroup>): String {
        val array = JSONArray()
        groups.forEach { group ->
            array.put(
                JSONObject()
                    .put("g", group.groupId)
                    .put("n", group.name)
                    .put("o", group.description)
                    .put("m", JSONArray(group.members.toList()))
                    .put("r", JSONArray(group.ready.toList()))
                    .put("l", group.left)
                    .put("p", group.pending.toJson())
                    .put("a", group.owner)
                    .put("b", group.revision)
                    .put("c", group.reach.toJson())
                    .put("d", JSONArray(group.informed.toList()))
                    .put("e", JSONArray(group.early.map { JSONArray(listOf(it.author, it.payload)) }))
                    .put("k", group.removed)
                    .put("x", group.dissolved)
                    .put("w", group.unrouted.toJson())
            )
        }
        return array.toString()
    }

    private fun decode(json: JSONObject): SayLoGroup {
        val members = json.getJSONArray("m").strings()
        return SayLoGroup(
            groupId = json.getString("g"),
            name = json.getString("n"),
            description = if (json.has("o")) json.getString("o") else null,
            members = members.toSet(),
            ready = json.getJSONArray("r").strings().toSet(),
            left = json.optBoolean("l"),
            pending = json.optJSONObject("p").toLists(),
            owner = json.optString("a").takeIf { it.isNotEmpty() } ?: SayLoGroup.ownerOfOldGroup(members),
            revision = json.optLong("b"),
            reach = json.optJSONObject("c").toLists().mapValues { it.value.toSet() },
            informed = json.optJSONArray("d")?.strings().orEmpty().toSet(),
            early = json.optJSONArray("e")?.let { array ->
                (0 until array.length()).map { array.getJSONArray(it).strings() }.map { EarlyGroupMessage(it[0], it[1]) }
            }.orEmpty(),
            removed = json.optBoolean("k"),
            dissolved = json.optBoolean("x"),
            unrouted = json.optJSONObject("w").toLists(),
        )
    }

    private fun Map<String, Collection<String>>.toJson() = JSONObject().also { json ->
        forEach { (key, values) -> json.put(key, JSONArray(values.toList())) }
    }

    private fun JSONObject?.toLists(): Map<String, List<String>> {
        if (this == null) return emptyMap()
        return keys().asSequence().associateWith { getJSONArray(it).strings() }
    }

    private fun JSONArray.strings(): List<String> = (0 until length()).map { getString(it) }

    private companion object {
        const val KEY = "groups"
        const val KEY_RECEIVED = "received"
        const val MAX_RECEIVED = 2000
    }
}
