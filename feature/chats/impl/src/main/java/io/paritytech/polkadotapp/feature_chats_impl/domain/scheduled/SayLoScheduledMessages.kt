package io.paritytech.polkadotapp.feature_chats_impl.domain.scheduled

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import dagger.hilt.android.qualifiers.ApplicationContext
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatId
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

class ScheduledMessage(
    val id: String,
    val chatIdHex: String,
    val text: String,
    val sendAt: Long,
)

/** Messages written now and sent later; they stay on this phone until their time comes. */
@Singleton
class SayLoScheduledMessages @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val prefs = context.getSharedPreferences("saylo_scheduled", Context.MODE_PRIVATE)

    @Synchronized
    fun schedule(chatId: ChatId, text: String, sendAt: Long) {
        val message = ScheduledMessage(UUID.randomUUID().toString(), chatId.value.value.toHex(), text, sendAt)
        save(all() + message)
        enqueue(message)
    }

    @Synchronized
    fun takeDue(now: Long): List<ScheduledMessage> {
        val (due, later) = all().partition { it.sendAt <= now }
        save(later)
        return due
    }

    fun chatIdOf(message: ScheduledMessage): ChatId = ChatId.fromRawValue(message.chatIdHex.fromHex())

    private fun enqueue(message: ScheduledMessage) {
        val delay = (message.sendAt - System.currentTimeMillis()).coerceAtLeast(0)
        val request = OneTimeWorkRequestBuilder<ScheduledMessageWorker>()
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("saylo_scheduled_${message.id}", ExistingWorkPolicy.REPLACE, request)
    }

    private fun all(): List<ScheduledMessage> = runCatching {
        val array = JSONArray(prefs.getString(KEY, "[]"))
        (0 until array.length()).map { index ->
            val json = array.getJSONObject(index)
            ScheduledMessage(json.getString("id"), json.getString("c"), json.getString("t"), json.getLong("at"))
        }
    }.getOrDefault(emptyList())

    private fun save(messages: List<ScheduledMessage>) {
        val array = JSONArray()
        messages.forEach { array.put(JSONObject().put("id", it.id).put("c", it.chatIdHex).put("t", it.text).put("at", it.sendAt)) }
        prefs.edit().putString(KEY, array.toString()).apply()
    }

    private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }

    private fun String.fromHex() = chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    private companion object {
        const val KEY = "queue"
    }
}
