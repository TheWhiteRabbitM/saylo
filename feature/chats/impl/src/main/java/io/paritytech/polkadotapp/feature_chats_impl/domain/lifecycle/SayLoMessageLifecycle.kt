package io.paritytech.polkadotapp.feature_chats_impl.domain.lifecycle

import io.paritytech.polkadotapp.common.data.storage.file.FileProvider
import android.net.Uri
import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatId
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessage
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageOrigin
import io.paritytech.polkadotapp.feature_chats_api.domain.model.isUser
import io.paritytech.polkadotapp.feature_chats_api.domain.model.privacyKey
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ChatMessageRepository
import io.paritytech.polkadotapp.feature_chats_impl.domain.profile.SayLoMessageMeta
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/** What tells a vanishing message from an ordinary one in the chat. */
data class MessageMark(val expiresAt: Long?, val isViewOnce: Boolean)

/**
 * Disappearing and view-once messages. Deleted ids become tombstones so the same statement,
 * re-delivered by sync, compaction or a push, is never stored again.
 */
@Singleton
class SayLoMessageLifecycle @Inject constructor(
    @ApplicationContext private val context: Context,
    private val chatMessageRepository: ChatMessageRepository,
    private val fileProvider: FileProvider,
) {
    private val prefs = context.getSharedPreferences("saylo_messages", Context.MODE_PRIVATE)
    private val mutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val timers = MutableStateFlow(readMap(KEY_TIMERS).mapValues { it.value.toInt() })
    private val expiries = readMap(KEY_EXPIRIES).mapValues { it.value.toLong() }.toMutableMap()
    private val viewOnce = readMap(KEY_VIEW_ONCE).toMutableMap()
    private val sentViewOnce = LinkedHashSet(prefs.getString(KEY_SENT_VIEW_ONCE, "")!!.split(',').filter { it.isNotEmpty() })
    private val marks = MutableStateFlow(readMarks())
    private val viewed = prefs.getStringSet(KEY_VIEWED, emptySet())!!.toMutableSet()
    private val tombstones = LinkedHashSet(prefs.getString(KEY_TOMBSTONES, "")!!.split(',').filter { it.isNotEmpty() })

    init {
        scope.launch {
            while (true) {
                runCatching { sweepExpired() }.onFailure { Timber.w(it, "Disappearing sweep failed") }
                delay(SWEEP_INTERVAL_MS)
            }
        }
    }

    fun observeMarks(): StateFlow<Map<String, MessageMark>> = marks.asStateFlow()

    fun observeTimers(): StateFlow<Map<String, Int>> = timers.asStateFlow()

    fun timerOf(chatId: ChatId): Int = timers.value[chatId.privacyKey()] ?: 0

    /** The user changed the timer: an "off" must reach the peer once, or their next message switches it back on. */
    fun setTimerByUser(chatId: ChatId, seconds: Int) {
        val key = chatId.privacyKey()
        val pending = prefs.getStringSet(KEY_PENDING_OFF, emptySet()).orEmpty()
        val updated = if (seconds <= 0 && timerOf(chatId) > 0) pending + key else pending - key
        prefs.edit().putStringSet(KEY_PENDING_OFF, updated).apply()
        setTimer(chatId, seconds)
    }

    private fun setTimer(chatId: ChatId, seconds: Int) {
        val key = chatId.privacyKey()
        saveTimers(if (seconds <= 0) timers.value - key else timers.value + (key to seconds))
    }

    private fun saveTimers(updated: Map<String, Int>) {
        timers.value = updated
        prefs.edit().putString(KEY_TIMERS, JSONObject(timers.value.mapValues { it.value.toString() }).toString()).apply()
    }

    fun isTombstoned(message: ChatMessage): Boolean = synchronized(tombstones) {
        message.id in tombstones ||
            (message.isDeletable() && awaitedKey(message.chatId, message.id, message.origin) in tombstones)
    }

    /**
     * The deletion arrived before its message: drop the message when it comes, but only from that chat and author,
     * since the id was chosen by whoever sent the deletion.
     */
    fun awaitDeletion(chatId: ChatId, messageId: String, author: ChatMessageOrigin) {
        if (!AWAITED_ID.matches(messageId)) return
        addTombstones(listOf(awaitedKey(chatId, messageId, author)))
    }

    private fun awaitedKey(chatId: ChatId, messageId: String, author: ChatMessageOrigin): String {
        val authorKey = (author as? ChatMessageOrigin.Contact)?.contactAccountId?.toString() ?: "us"
        return "${chatId.privacyKey()}/$messageId/$authorKey"
    }

    suspend fun deleteNow(messages: List<ChatMessage>) {
        messages.filter { it.origin.isUser() }.forEach(::rememberLocalFiles)
        delete(messages.map { it.id })
    }

    fun isViewOnce(messageId: String): Boolean = synchronized(viewOnce) { messageId in viewOnce }

    /** A message meant to vanish must not outlive itself in a backup. */
    fun isTransient(messageId: String): Boolean = isViewOnce(messageId) ||
        synchronized(sentViewOnce) { messageId in sentViewOnce } ||
        synchronized(expiries) { messageId in expiries }

    /** Brings back a timer from a backup, unless the chat already has one. */
    @Synchronized
    fun restoreTimer(chatKey: String, seconds: Int) {
        if (seconds !in 1..MAX_TIMER_SECONDS || chatKey in timers.value) return
        saveTimers(timers.value + (chatKey to seconds))
    }

    /** Meta to attach to an outgoing text in [chatId]. */
    fun outgoingMeta(chatId: ChatId, sendViewOnce: Boolean): Map<String, String> = buildMap {
        val timer = timerOf(chatId)
        val key = chatId.privacyKey()
        val pendingOff = prefs.getStringSet(KEY_PENDING_OFF, emptySet()).orEmpty()
        if (timer > 0) {
            put(SayLoMessageMeta.EXPIRES_IN_SECONDS, timer.toString())
        } else if (key in pendingOff) {
            put(SayLoMessageMeta.EXPIRES_IN_SECONDS, "0")
            prefs.edit().putStringSet(KEY_PENDING_OFF, pendingOff - key).apply()
        }
        if (sendViewOnce) put(SayLoMessageMeta.VIEW_ONCE, "1")
    }

    /** Applies the meta of a message we sent or received to its local copy. */
    fun track(message: ChatMessage, meta: Map<String, String>, incoming: Boolean) {
        if (incoming && meta[SayLoMessageMeta.EXPIRES_IN_SECONDS] == "0") setTimer(message.chatId, 0)
        val expiresIn = meta[SayLoMessageMeta.EXPIRES_IN_SECONDS]?.toIntOrNull()?.takeIf { it in 1..MAX_TIMER_SECONDS }
        if (expiresIn != null) {
            synchronized(expiries) { expiries[message.id] = System.currentTimeMillis() + expiresIn * 1000L }
            persistExpiries()
            rememberLocalFiles(message)
            if (incoming) setTimer(message.chatId, expiresIn)
        }
        // Our own copy stays readable: deleting it before the session transmits it would lose the message.
        if (incoming && meta[SayLoMessageMeta.VIEW_ONCE] != null) {
            synchronized(viewOnce) { viewOnce[message.id] = message.chatId.privacyKey() }
            prefs.edit().putString(KEY_VIEW_ONCE, JSONObject(viewOnce.toMap()).toString()).apply()
        }
        if (!incoming && meta[SayLoMessageMeta.VIEW_ONCE] != null) {
            synchronized(sentViewOnce) {
                sentViewOnce.add(message.id)
                while (sentViewOnce.size > MAX_SENT_VIEW_ONCE) sentViewOnce.remove(sentViewOnce.first())
            }
            persistSentViewOnce()
        }
        marks.value = readMarks()
    }

    private fun rememberLocalFiles(message: ChatMessage) {
        val localFiles = (message.content as? ChatMessage.Content.RichText)?.attachments.orEmpty().mapNotNull { it.uri?.toString() }
        if (localFiles.isNotEmpty()) prefs.edit().putStringSet(KEY_FILES_PREFIX + message.id, localFiles.toSet()).apply()
    }

    private fun readMarks(): Map<String, MessageMark> {
        val expiring = synchronized(expiries) { expiries.toMap() }
        val once = synchronized(viewOnce) { viewOnce.keys.toSet() } + synchronized(sentViewOnce) { sentViewOnce.toSet() }
        return (expiring.keys + once).associateWith { MessageMark(expiresAt = expiring[it], isViewOnce = it in once) }
    }

    private fun persistSentViewOnce() {
        prefs.edit().putString(KEY_SENT_VIEW_ONCE, synchronized(sentViewOnce) { sentViewOnce.joinToString(",") }).apply()
    }

    /** A view-once message was shown on screen; it is deleted when its chat is closed. */
    fun markViewed(messageId: String) {
        val added = synchronized(viewed) { viewed.add(messageId) }
        if (added) prefs.edit().putStringSet(KEY_VIEWED, viewed.toSet()).apply()
    }

    fun onChatClosed(chatId: ChatId) {
        val key = chatId.privacyKey()
        val toDelete = synchronized(viewOnce) {
            viewOnce.filter { (id, chat) -> chat == key && id in viewed }.keys.toList()
        }
        if (toDelete.isEmpty()) return
        scope.launch { delete(toDelete) }
    }

    private suspend fun sweepExpired() {
        val now = System.currentTimeMillis()
        val due = synchronized(expiries) { expiries.filterValues { it <= now }.keys.toList() }
        if (due.isNotEmpty()) delete(due)
    }

    private suspend fun delete(ids: List<String>) = mutex.withLock {
        addTombstones(ids)

        ids.forEach { id ->
            runCatching { chatMessageRepository.removeMessage(id) }.onFailure { Timber.w(it, "Could not delete $id") }
            deleteLocalFiles(id)
        }

        synchronized(expiries) { ids.forEach(expiries::remove) }
        synchronized(viewOnce) { ids.forEach(viewOnce::remove) }
        synchronized(viewed) { viewed.removeAll(ids.toSet()) }
        synchronized(sentViewOnce) { sentViewOnce.removeAll(ids.toSet()) }
        persistSentViewOnce()
        persistExpiries()
        prefs.edit()
            .putString(KEY_VIEW_ONCE, JSONObject(viewOnce.toMap()).toString())
            .putStringSet(KEY_VIEWED, viewed.toSet())
            .apply()
        marks.value = readMarks()
    }

    private fun addTombstones(keys: List<String>) {
        val stored = synchronized(tombstones) {
            tombstones.addAll(keys)
            while (tombstones.size > MAX_TOMBSTONES) tombstones.remove(tombstones.first())
            tombstones.joinToString(",")
        }
        prefs.edit().putString(KEY_TOMBSTONES, stored).apply()
    }

    /** Photos and files of an expired message: our uploaded copy and any downloaded copy, not just the bubble. */
    private fun deleteLocalFiles(messageId: String) {
        prefs.getStringSet(KEY_FILES_PREFIX + messageId, emptySet()).orEmpty().forEach { uri ->
            runCatching { context.contentResolver.delete(Uri.parse(uri), null, null) }
                .onFailure { Timber.w(it, "Could not delete file of $messageId") }
        }
        prefs.edit().remove(KEY_FILES_PREFIX + messageId).apply()

        val prefix = messageId.replace(UNSAFE_FILE_NAME_CHARACTERS, "_") + "-"
        runCatching {
            fileProvider.getFileInScopedStorage("downloads").listFiles { file -> file.name.startsWith(prefix) }?.forEach { it.delete() }
        }.onFailure { Timber.w(it, "Could not delete downloads of $messageId") }
    }

    private fun persistExpiries() {
        val snapshot = synchronized(expiries) { expiries.mapValues { it.value.toString() } }
        prefs.edit().putString(KEY_EXPIRIES, JSONObject(snapshot).toString()).apply()
    }

    private fun readMap(key: String): Map<String, String> = runCatching {
        val json = JSONObject(prefs.getString(key, "{}")!!)
        json.keys().asSequence().associateWith { json.getString(it) }
    }.getOrDefault(emptyMap())

    companion object {
        val TIMER_OPTIONS = listOf(0, 3600, 86_400, 604_800)
        private const val MAX_TIMER_SECONDS = 604_800
        private const val SWEEP_INTERVAL_MS = 30_000L
        private const val MAX_TOMBSTONES = 5000
        private const val MAX_SENT_VIEW_ONCE = 1000
        private const val KEY_SENT_VIEW_ONCE = "sent_view_once"
        private const val KEY_TIMERS = "timers"
        private const val KEY_PENDING_OFF = "timers_pending_off"
        private const val KEY_EXPIRIES = "expiries"
        private const val KEY_VIEW_ONCE = "view_once"
        private const val KEY_VIEWED = "viewed"
        private const val KEY_TOMBSTONES = "tombstones"
        private const val KEY_FILES_PREFIX = "files_"
        private val AWAITED_ID = Regex("[A-Za-z0-9:-]{1,100}")
        private val UNSAFE_FILE_NAME_CHARACTERS = Regex("[^A-Za-z0-9-]")
    }
}
