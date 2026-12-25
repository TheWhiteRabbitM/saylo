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

/**
 * Group membership kept on this device only. Members are 0x-prefixed lowercase account ids;
 * [SayLoGroup.ready] holds the members we have seen a group envelope from, i.e. who run SayLo.
 */
data class SayLoGroup(
    val groupId: String,
    val name: String,
    val members: Set<String>,
    val ready: Set<String>,
    val left: Boolean,
    /** Wire texts waiting for members who have not answered yet, delivered once they do. */
    val pending: Map<String, List<String>>,
)

@Singleton
class SayLoGroupStore @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val prefs = context.getSharedPreferences("saylo_groups", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(load())

    fun observe(): StateFlow<Map<String, SayLoGroup>> = state.asStateFlow()

    fun get(groupId: String): SayLoGroup? = state.value[groupId]

    @Synchronized
    fun put(group: SayLoGroup) {
        state.update { it + (group.groupId to group) }
        prefs.edit().putString(KEY, encode(state.value.values)).apply()
    }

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
                    .put("m", JSONArray(group.members.toList()))
                    .put("r", JSONArray(group.ready.toList()))
                    .put("l", group.left)
                    .put("p", JSONObject().apply { group.pending.forEach { (member, texts) -> put(member, JSONArray(texts)) } })
            )
        }
        return array.toString()
    }

    private fun decode(json: JSONObject) = SayLoGroup(
        groupId = json.getString("g"),
        name = json.getString("n"),
        members = json.getJSONArray("m").strings(),
        ready = json.getJSONArray("r").strings(),
        left = json.optBoolean("l"),
        pending = json.optJSONObject("p")?.let { pending ->
            pending.keys().asSequence().associateWith { key -> pending.getJSONArray(key).let { a -> (0 until a.length()).map { a.getString(it) } } }
        }.orEmpty(),
    )

    private fun JSONArray.strings(): Set<String> = (0 until length()).map { getString(it) }.toSet()

    private companion object {
        const val KEY = "groups"
    }
}
