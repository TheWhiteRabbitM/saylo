package io.paritytech.polkadotapp.feature_chats_impl.domain.lifecycle

import io.novasama.substrate_sdk_android.extensions.toHexString
import io.paritytech.polkadotapp.common.utils.sha256

/** Deletions that arrived before their message. Every author has their own room, so the others' are never pushed out. */
internal class AwaitedDeletions(stored: Collection<String>) {
    private val keys = LinkedHashSet(stored)

    @Synchronized
    fun add(chatKey: String, messageId: String, authorKey: String) {
        val key = keyOf(chatKey, messageId, authorKey)
        keys.remove(key)
        keys.add(key)

        val ofAuthor = keys.filter { authorOf(it) == authorKey }
        keys.removeAll(ofAuthor.dropLast(MAX_PER_AUTHOR).toSet())
        while (keys.size > MAX_TOTAL) keys.remove(oldestOfBusiestAuthor())
    }

    /** They used to be stored with the message id as it is. */
    fun addOld(key: String) = add(
        chatKey = key.substringBefore('/'),
        messageId = key.substringAfter('/').substringBeforeLast('/'),
        authorKey = authorOf(key),
    )

    @Synchronized
    fun contains(chatKey: String, messageId: String, authorKey: String): Boolean = keyOf(chatKey, messageId, authorKey) in keys

    @Synchronized
    fun stored(): List<String> = keys.toList()

    private fun oldestOfBusiestAuthor(): String = keys.groupBy(::authorOf).values.maxBy { it.size }.first()

    private fun keyOf(chatKey: String, messageId: String, authorKey: String) = "$chatKey/${messageId.encodeToByteArray().sha256().toHexString()}/$authorKey"

    private fun authorOf(key: String): String = key.substringAfterLast('/')

    companion object {
        const val MAX_PER_AUTHOR = 200
        const val MAX_TOTAL = 1000
    }
}
