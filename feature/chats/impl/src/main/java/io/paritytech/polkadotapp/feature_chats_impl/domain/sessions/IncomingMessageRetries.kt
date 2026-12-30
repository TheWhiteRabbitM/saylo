package io.paritytech.polkadotapp.feature_chats_impl.domain.sessions

import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageId

/** What is remembered of incoming messages between one delivery and the next, for as long as the app runs. */
internal class IncomingMessageRetries {
    private val attempts = LinkedHashMap<ChatMessageId, Int>()
    private val awaitingNotice = LinkedHashSet<ChatMessageId>()

    /** Counts a failed attempt. True when the message should not be tried again. */
    @Synchronized
    fun isLastAttempt(messageId: ChatMessageId): Boolean {
        val count = (attempts.remove(messageId) ?: 0) + 1
        if (count >= MAX_ATTEMPTS) return true

        attempts[messageId] = count
        while (attempts.size > MAX_REMEMBERED) attempts.remove(attempts.keys.first())
        return false
    }

    @Synchronized
    fun forgetAttempts(messageId: ChatMessageId) {
        attempts.remove(messageId)
    }

    @Synchronized
    fun awaitNotice(messageIds: List<ChatMessageId>) {
        awaitingNotice.addAll(messageIds)
        while (awaitingNotice.size > MAX_REMEMBERED) awaitingNotice.remove(awaitingNotice.first())
    }

    @Synchronized
    fun isAwaitingNotice(messageId: ChatMessageId): Boolean = messageId in awaitingNotice

    @Synchronized
    fun forgetNotice(messageId: ChatMessageId) {
        awaitingNotice.remove(messageId)
    }

    private companion object {
        const val MAX_ATTEMPTS = 3
        const val MAX_REMEMBERED = 2000
    }
}
