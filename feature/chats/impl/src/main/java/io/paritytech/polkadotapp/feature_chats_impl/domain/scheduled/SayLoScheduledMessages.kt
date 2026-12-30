package io.paritytech.polkadotapp.feature_chats_impl.domain.scheduled

import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageId
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatId
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

class ScheduledMessage(
    val id: String,
    val chatIdHex: String,
    val text: String,
    val sendAt: Long,
    val replyTo: String? = null,
)

/** Messages written now and sent later; they stay on this phone until their time comes. */
@Singleton
class SayLoScheduledMessages @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val prefs = context.getSharedPreferences("saylo_scheduled", Context.MODE_PRIVATE)
    private val alarmManager = context.getSystemService(AlarmManager::class.java)

    private val alarmIntent by lazy {
        PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, ScheduledMessageReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    @Synchronized
    fun schedule(chatId: ChatId, text: String, sendAt: Long, replyTo: ChatMessageId? = null) {
        val message = ScheduledMessage(UUID.randomUUID().toString(), chatId.value.value.toHex(), text, sendAt, replyTo)
        save(all() + message)
        arm()
    }

    @Synchronized
    fun due(now: Long): List<ScheduledMessage> = all().filter { it.sendAt <= now }

    @Synchronized
    fun of(chatId: ChatId): List<ScheduledMessage> {
        val chatIdHex = chatId.value.value.toHex()
        return all().filter { it.chatIdHex == chatIdHex }.sortedBy { it.sendAt }
    }

    @Synchronized
    fun remove(message: ScheduledMessage) = cancel(message.id)

    @Synchronized
    fun cancel(id: String) = save(all().filterNot { it.id == id })

    @Synchronized
    fun cancelAll(chatId: ChatId) {
        val chatIdHex = chatId.value.value.toHex()
        save(all().filterNot { it.chatIdHex == chatIdHex })
    }

    /** False when it was cancelled in the meantime. */
    @Synchronized
    fun isPending(message: ScheduledMessage): Boolean = all().any { it.id == message.id }

    /** Sets the alarm for the next message. Android forgets alarms when the phone or the app restarts. */
    @Synchronized
    fun arm() {
        val now = System.currentTimeMillis()
        val next = all().map { it.sendAt }.filter { it > now }.minOrNull() ?: return

        // Without the exact alarm permission Android may still take some minutes more.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()) {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, alarmIntent)
        } else {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, alarmIntent)
        }
    }

    fun chatIdOf(message: ScheduledMessage): ChatId = ChatId.fromRawValue(message.chatIdHex.fromHex())

    private fun all(): List<ScheduledMessage> = runCatching {
        val array = JSONArray(prefs.getString(KEY, "[]"))
        (0 until array.length()).map { index ->
            val json = array.getJSONObject(index)
            ScheduledMessage(json.getString("id"), json.getString("c"), json.getString("t"), json.getLong("at"), json.optString("r").ifEmpty { null })
        }
    }.getOrDefault(emptyList())

    private fun save(messages: List<ScheduledMessage>) {
        val array = JSONArray()
        messages.forEach {
            array.put(JSONObject().put("id", it.id).put("c", it.chatIdHex).put("t", it.text).put("at", it.sendAt).putOpt("r", it.replyTo))
        }
        prefs.edit().putString(KEY, array.toString()).apply()
    }

    private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }

    private fun String.fromHex() = chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    private companion object {
        const val KEY = "queue"
    }
}
