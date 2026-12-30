package io.paritytech.polkadotapp.feature_chats_impl.domain.lifecycle

import io.paritytech.polkadotapp.feature_chats_impl.data.repository.FileDownloadRepository
import io.paritytech.polkadotapp.common.data.storage.file.FileProvider
import io.paritytech.polkadotapp.common.utils.logFailure
import io.paritytech.polkadotapp.common.utils.runCancellableCatching
import android.net.Uri
import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatId
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessage
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageOrigin
import io.paritytech.polkadotapp.feature_chats_api.domain.model.isUser
import io.paritytech.polkadotapp.feature_chats_api.domain.model.privacyKey
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.AlwaysFailCustomContentDecoder
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ChatMessageRepository
import io.paritytech.polkadotapp.feature_chats_impl.data.storage.DOWNLOADS_DIRECTORY
import io.paritytech.polkadotapp.feature_chats_impl.data.storage.downloadPrefixOf
import io.paritytech.polkadotapp.feature_chats_impl.data.storage.oldDownloadPrefixOf
import io.paritytech.polkadotapp.feature_chats_impl.domain.profile.SayLoMessageMeta
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import timber.log.Timber
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration

/** What tells a vanishing message from an ordinary one in the chat. */
data class MessageMark(val expiresAt: Long?, val isViewOnce: Boolean, val isCovered: Boolean, val closesAt: Long?)

/**
 * Disappearing and view-once messages. Deleted ids become tombstones so the same statement,
 * re-delivered by sync, compaction or a push, is never stored again.
 */
@Singleton
class SayLoMessageLifecycle @Inject constructor(
    @ApplicationContext private val context: Context,
    private val chatMessageRepository: ChatMessageRepository,
    private val fileProvider: FileProvider,
    private val fileDownloadRepository: FileDownloadRepository,
) {
    private val prefs = context.getSharedPreferences("saylo_messages", Context.MODE_PRIVATE)
    private val mutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val timers = MutableStateFlow(readMap(KEY_TIMERS).mapValues { it.value.toInt() })
    private val expiries = readMap(KEY_EXPIRIES).mapValues { it.value.toLong() }.toMutableMap()
    private val viewOnce = ViewOnceInbox(readMap(KEY_VIEW_ONCE))
    private val sentViewOnce = LinkedHashSet(readIds(KEY_SENT_VIEW_ONCE))
    private val marks = MutableStateFlow(readMarks())
    private val tombstones: LinkedHashSet<String>
    private val awaitedDeletions: AwaitedDeletions

    init {
        // Awaited deletions used to be kept among the tombstones, and are the only ones with a slash.
        val (oldAwaited, deleted) = readIds(KEY_TOMBSTONES).partition { '/' in it }
        tombstones = LinkedHashSet(deleted)
        awaitedDeletions = AwaitedDeletions(readIds(KEY_AWAITED_DELETIONS))
        if (oldAwaited.isNotEmpty()) {
            oldAwaited.forEach(awaitedDeletions::addOld)
            prefs.edit()
                .putString(KEY_AWAITED_DELETIONS, awaitedDeletions.stored().joinToString(","))
                .putString(KEY_TOMBSTONES, deleted.joinToString(","))
                .apply()
        }

        scope.launch {
            // Opened before the app was closed or killed: their time is over.
            val opened = prefs.getStringSet(KEY_VIEWED, emptySet()).orEmpty().toList()
            if (opened.isNotEmpty()) delete(opened)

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

    fun isTombstoned(message: ChatMessage): Boolean {
        if (synchronized(tombstones) { message.id in tombstones }) return true
        return message.isDeletable() && awaitedDeletions.contains(message.chatId.privacyKey(), message.id, message.origin.authorKey())
    }

    /**
     * The deletion arrived before its message: drop the message when it comes, but only from that chat and author,
     * since the id was chosen by whoever sent the deletion.
     */
    fun awaitDeletion(chatId: ChatId, messageId: String, author: ChatMessageOrigin) {
        if (!AWAITED_ID.matches(messageId)) return
        awaitedDeletions.add(chatId.privacyKey(), messageId, author.authorKey())
        prefs.edit().putString(KEY_AWAITED_DELETIONS, awaitedDeletions.stored().joinToString(",")).apply()
    }

    private fun ChatMessageOrigin.authorKey(): String = (this as? ChatMessageOrigin.Contact)?.contactAccountId?.toString() ?: "us"

    suspend fun deleteNow(messages: List<ChatMessage>) {
        messages.filter { it.origin.isUser() }.forEach(::rememberLocalFiles)
        delete(messages.map { it.id })
    }

    /** Received to be viewed once, whether still covered or already open. */
    fun isViewOnce(messageId: String): Boolean = viewOnce.contains(messageId)

    fun isCovered(messageId: String): Boolean = viewOnce.isCovered(messageId)

    fun isSentViewOnce(messageId: String): Boolean = synchronized(sentViewOnce) { messageId in sentViewOnce }

    /** Must run before the messages are stored, or an open chat would show them uncovered for a moment. */
    fun coverViewOnce(messages: List<ChatMessage>) {
        val added = messages.filter { it.origin is ChatMessageOrigin.Contact && it.isMarkedViewOnce() }
            .map { viewOnce.receive(it.id, it.chatId.privacyKey()) }
        if (added.none { it }) return

        persistViewOnce()
        marks.value = readMarks()
    }

    private fun ChatMessage.isMarkedViewOnce(): Boolean {
        val text = when (val content = content) {
            is ChatMessage.Content.Text -> content.text
            is ChatMessage.Content.RichText -> content.text
            else -> null
        }
        return text?.let(SayLoMessageMeta::extract)?.containsKey(SayLoMessageMeta.VIEW_ONCE) == true
    }

    /** Uncovers a message and deletes it when [visibleFor] is over. */
    fun openViewOnce(messageId: String, visibleFor: Duration) {
        if (!viewOnce.open(messageId, System.currentTimeMillis() + visibleFor.inWholeMilliseconds)) return

        persistViewOnce()
        marks.value = readMarks()
        scope.launch {
            delay(visibleFor)
            delete(listOf(messageId))
        }
    }

    /** A message meant to vanish must not outlive itself in a backup. */
    fun isTransient(messageId: String): Boolean = isViewOnce(messageId) ||
        isSentViewOnce(messageId) ||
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

    /** Applies the meta of a message we sent or received to its local copy. Doing it again gives the message no more time. */
    fun track(message: ChatMessage, meta: Map<String, String>, incoming: Boolean) {
        if (synchronized(expiries) { message.id in expiries }) return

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
            viewOnce.receive(message.id, message.chatId.privacyKey())
            persistViewOnce()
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

    /** For the hidden messages that carry a vanishing group message from member to member. */
    fun expireIn(messageId: String, lifetime: Duration) {
        synchronized(expiries) { expiries[messageId] = System.currentTimeMillis() + lifetime.inWholeMilliseconds }
        persistExpiries()
    }

    /** Meta for the new text of a message that is already counting down, or empty for an ordinary one. */
    fun remainingMeta(messageId: String): Map<String, String> = buildMap {
        val expiresAt = synchronized(expiries) { expiries[messageId] }
        if (expiresAt != null) {
            val seconds = ((expiresAt - System.currentTimeMillis()) / 1000).coerceAtLeast(1)
            put(SayLoMessageMeta.EXPIRES_IN_SECONDS, seconds.toString())
        }
        if (isSentViewOnce(messageId)) put(SayLoMessageMeta.VIEW_ONCE, "1")
    }

    private fun rememberLocalFiles(message: ChatMessage) {
        val localFiles = (message.content as? ChatMessage.Content.RichText)?.attachments.orEmpty().mapNotNull { it.uri?.toString() }
        if (localFiles.isNotEmpty()) prefs.edit().putStringSet(KEY_FILES_PREFIX + message.id, localFiles.toSet()).apply()
    }

    private fun readMarks(): Map<String, MessageMark> {
        val expiring = synchronized(expiries) { expiries.toMap() }
        val opened = viewOnce.opened()
        val once = viewOnce.received().keys + synchronized(sentViewOnce) { sentViewOnce.toSet() }
        return (expiring.keys + once).associateWith {
            MessageMark(
                expiresAt = expiring[it],
                isViewOnce = it in once,
                isCovered = viewOnce.isCovered(it),
                closesAt = opened[it],
            )
        }
    }

    private fun persistViewOnce() {
        prefs.edit()
            .putString(KEY_VIEW_ONCE, JSONObject(viewOnce.received()).toString())
            .putStringSet(KEY_VIEWED, viewOnce.opened().keys)
            .apply()
    }

    private fun persistSentViewOnce() {
        prefs.edit().putString(KEY_SENT_VIEW_ONCE, synchronized(sentViewOnce) { sentViewOnce.joinToString(",") }).apply()
    }

    /** The chat is no longer on screen: open view-once messages don't wait for their time to end. */
    fun onChatClosed(chatId: ChatId) {
        val toDelete = viewOnce.openedIn(chatId.privacyKey())
        if (toDelete.isEmpty()) return
        scope.launch { delete(toDelete) }
    }

    /** Written while offline: deleting it now would mean it never leaves. */
    private suspend fun isStillOnThisPhoneOnly(messageId: String): Boolean {
        val message = chatMessageRepository.subscribeMessageById(messageId, AlwaysFailCustomContentDecoder()).first() ?: return false
        return message.origin is ChatMessageOrigin.User &&
            (message.status == ChatMessage.Status.NEW || message.status == ChatMessage.Status.PROCESSING)
    }

    private suspend fun sweepExpired() {
        val now = System.currentTimeMillis()
        val due = synchronized(expiries) { expiries.filterValues { it <= now }.keys.toList() }
            .filterNot { isStillOnThisPhoneOnly(it) }
        if (due.isNotEmpty()) delete(due)
    }

    private suspend fun delete(ids: List<String>) = mutex.withLock {
        addTombstones(ids)

        ids.forEach { id ->
            val oldDownloads = runCancellableCatching { oldDownloadsOf(id) }.logFailure("Could not look for old downloads").getOrDefault(emptyList())
            runCatching { fileDownloadRepository.cancel(id) }.onFailure { Timber.w(it, "Could not stop the download of $id") }
            runCatching { chatMessageRepository.removeMessage(id) }.onFailure { Timber.w(it, "Could not delete $id") }
            deleteLocalFiles(id)
            if (oldDownloads.isNotEmpty()) {
                runCancellableCatching { deleteUnlessShown(oldDownloads) }.logFailure("Could not delete old downloads")
            }
        }

        synchronized(expiries) { ids.forEach(expiries::remove) }
        viewOnce.remove(ids)
        synchronized(sentViewOnce) { sentViewOnce.removeAll(ids.toSet()) }
        persistSentViewOnce()
        persistExpiries()
        persistViewOnce()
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

        runCatching { downloadsStartingWith(downloadPrefixOf(messageId)).forEach { it.delete() } }
            .onFailure { Timber.w(it, "Could not delete downloads of $messageId") }
    }

    /** An old name may match several messages, so it takes the message itself to tell which files are its own. */
    private suspend fun oldDownloadsOf(messageId: String): List<File> {
        val files = downloadsStartingWith(oldDownloadPrefixOf(messageId))
        if (files.isEmpty()) return emptyList()

        val message = chatMessageRepository.subscribeMessageById(messageId, AlwaysFailCustomContentDecoder()).first()
        val unfinished = fileDownloadRepository.getFilePath(messageId)?.substringAfterLast('/')
        val names = listOfNotNull(message).attachmentFileNames() + listOfNotNull(unfinished)
        return files.filter { it.name in names }
    }

    private suspend fun deleteUnlessShown(files: List<File>) {
        val shown = chatMessageRepository.getRichTextMessages().attachmentFileNames()
        files.filter { it.name !in shown }.forEach { it.delete() }
    }

    private fun downloadsStartingWith(prefix: String): List<File> =
        fileProvider.getFileInScopedStorage(DOWNLOADS_DIRECTORY).listFiles { file -> file.name.startsWith(prefix) }.orEmpty().toList()

    private fun List<ChatMessage>.attachmentFileNames(): Set<String> =
        flatMap { (it.content as? ChatMessage.Content.RichText)?.attachments.orEmpty() }
            .mapNotNull { it.uri?.lastPathSegment?.substringAfterLast('/') }
            .toSet()

    private fun persistExpiries() {
        val snapshot = synchronized(expiries) { expiries.mapValues { it.value.toString() } }
        prefs.edit().putString(KEY_EXPIRIES, JSONObject(snapshot).toString()).apply()
    }

    private fun readIds(key: String): List<String> = prefs.getString(key, "")!!.split(',').filter { it.isNotEmpty() }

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
        private const val KEY_AWAITED_DELETIONS = "awaited_deletions"
        private const val KEY_FILES_PREFIX = "files_"
        private val AWAITED_ID = Regex("[A-Za-z0-9:-]{1,100}")
    }
}
