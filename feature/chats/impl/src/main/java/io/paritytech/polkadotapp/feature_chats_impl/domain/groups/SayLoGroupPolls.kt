package io.paritytech.polkadotapp.feature_chats_impl.domain.groups

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import io.paritytech.polkadotapp.common.R as RCommon
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

class SayLoPoll(
    val groupId: String,
    val pollId: String,
    val localMessageId: String,
    val question: String,
    val options: List<String>,
    val votes: Map<String, Int>,
)

/** Group polls kept on this device: one vote per member, the latest vote wins. */
@Singleton
class SayLoGroupPolls @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val prefs = context.getSharedPreferences("saylo_polls", Context.MODE_PRIVATE)

    fun byLocalMessage(localMessageId: String): SayLoPoll? = all().firstOrNull { it.localMessageId == localMessageId }

    fun byPollId(groupId: String, pollId: String): SayLoPoll? = all().firstOrNull { it.groupId == groupId && it.pollId == pollId }

    fun ofGroup(groupId: String): List<SayLoPoll> = all().filter { it.groupId == groupId }

    @Synchronized
    fun put(poll: SayLoPoll) {
        val others = all().filterNot { it.groupId == poll.groupId && it.pollId == poll.pollId }
        save(others + poll)
    }

    fun withVote(poll: SayLoPoll, voter: String, optionIndex: Int): SayLoPoll? {
        if (optionIndex !in poll.options.indices) return null
        return SayLoPoll(poll.groupId, poll.pollId, poll.localMessageId, poll.question, poll.options, poll.votes + (voter to optionIndex))
    }

    fun render(poll: SayLoPoll): String = buildString {
        append("\uD83D\uDCCA ").append(poll.question).append("\n\n")
        val total = poll.votes.size
        poll.options.forEachIndexed { index, option ->
            val count = poll.votes.values.count { it == index }
            val filled = if (total == 0) 0 else (count * BAR_LENGTH + total / 2) / total
            append(index + 1).append(". ").append(option).append('\n')
            append("   ").append("\u2588".repeat(filled)).append("\u2591".repeat(BAR_LENGTH - filled))
            append("  ").append(count).append('\n')
        }
        append('\n').append(context.getString(RCommon.string.groups_poll_vote_hint))
    }

    private fun all(): List<SayLoPoll> = runCatching {
        val array = JSONArray(prefs.getString(KEY, "[]"))
        (0 until array.length()).map { index ->
            val json = array.getJSONObject(index)
            val options = json.getJSONArray("o")
            val votes = json.getJSONObject("v")
            SayLoPoll(
                groupId = json.getString("g"),
                pollId = json.getString("p"),
                localMessageId = json.getString("l"),
                question = json.getString("q"),
                options = (0 until options.length()).map { options.getString(it) },
                votes = votes.keys().asSequence().associateWith { votes.getInt(it) },
            )
        }
    }.getOrDefault(emptyList())

    private fun save(polls: List<SayLoPoll>) {
        val array = JSONArray()
        polls.groupBy { it.groupId }.values.flatMap { it.takeLast(MAX_POLLS_PER_GROUP) }.forEach { poll ->
            array.put(
                JSONObject()
                    .put("g", poll.groupId)
                    .put("p", poll.pollId)
                    .put("l", poll.localMessageId)
                    .put("q", poll.question)
                    .put("o", JSONArray(poll.options))
                    .put("v", JSONObject(poll.votes))
            )
        }
        prefs.edit().putString(KEY, array.toString()).apply()
    }

    private companion object {
        const val KEY = "polls"
        const val BAR_LENGTH = 10
        const val MAX_POLLS_PER_GROUP = 50
    }
}
