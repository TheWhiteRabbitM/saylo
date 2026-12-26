package io.paritytech.polkadotapp.feature_chats_impl.domain.lifecycle

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** View-once messages we received: covered until the user opens them, then visible until they close. */
class ViewOnceInbox(received: Map<String, String>) {
    private val chatKeys = received.toMutableMap()
    private val closingTimes = mutableMapOf<String, Long>()

    @Synchronized
    fun receive(messageId: String, chatKey: String): Boolean = chatKeys.putIfAbsent(messageId, chatKey) == null

    @Synchronized
    fun contains(messageId: String): Boolean = messageId in chatKeys

    @Synchronized
    fun isCovered(messageId: String): Boolean = messageId in chatKeys && messageId !in closingTimes

    /** Whether this call opened the message: a second one must not give it more time. */
    @Synchronized
    fun open(messageId: String, closesAt: Long): Boolean {
        if (!isCovered(messageId)) return false
        closingTimes[messageId] = closesAt
        return true
    }

    @Synchronized
    fun openedIn(chatKey: String): List<String> = closingTimes.keys.filter { chatKeys[it] == chatKey }

    @Synchronized
    fun opened(): Map<String, Long> = closingTimes.toMap()

    @Synchronized
    fun received(): Map<String, String> = chatKeys.toMap()

    @Synchronized
    fun remove(messageIds: List<String>) = messageIds.forEach {
        chatKeys.remove(it)
        closingTimes.remove(it)
    }

    companion object {
        private val MIN_VISIBLE = 10.seconds
        private val MAX_VISIBLE = 60.seconds
        private const val CHARACTERS_PER_EXTRA_SECOND = 15

        fun visibleFor(textLength: Int): Duration =
            (MIN_VISIBLE + (textLength / CHARACTERS_PER_EXTRA_SECOND).seconds).coerceAtMost(MAX_VISIBLE)
    }
}
