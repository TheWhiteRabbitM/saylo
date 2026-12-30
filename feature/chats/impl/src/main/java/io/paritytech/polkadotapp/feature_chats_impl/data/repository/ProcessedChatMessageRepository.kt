package io.paritytech.polkadotapp.feature_chats_impl.data.repository

import io.paritytech.polkadotapp.common.utils.CoroutineDispatchers
import io.paritytech.polkadotapp.database.dao.ProcessedChatMessageDao
import io.paritytech.polkadotapp.database.model.ProcessedChatMessageLocal
import io.paritytech.polkadotapp.database.model.ReceivedChatMessageLocal
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageId
import kotlinx.coroutines.withContext
import javax.inject.Inject

interface ProcessedChatMessageRepository {
    suspend fun tryMarkProcessed(messageIds: List<ChatMessageId>): Set<ChatMessageId>

    suspend fun tryMarkProcessed(messageId: ChatMessageId): Boolean

    suspend fun getProcessed(messageIds: List<ChatMessageId>): Set<ChatMessageId>

    /** Received ids are remembered after their messages are deleted, unlike processed ones. */
    suspend fun markReceived(messageIds: List<ChatMessageId>)

    suspend fun getReceived(messageIds: List<ChatMessageId>): Set<ChatMessageId>
}

internal class RealProcessedChatMessageRepository @Inject constructor(
    private val dao: ProcessedChatMessageDao,
    private val coroutineDispatchers: CoroutineDispatchers,
) : ProcessedChatMessageRepository {
    override suspend fun tryMarkProcessed(messageIds: List<ChatMessageId>): Set<ChatMessageId> {
        if (messageIds.isEmpty()) return emptySet()

        return withContext(coroutineDispatchers.io) {
            val rowIds = dao.insertIfNotExists(messageIds.map(::ProcessedChatMessageLocal))
            messageIds.filterIndexed { index, _ -> rowIds[index] >= 0 }.toSet()
        }
    }

    override suspend fun tryMarkProcessed(messageId: ChatMessageId): Boolean {
        return tryMarkProcessed(listOf(messageId)).isNotEmpty()
    }

    override suspend fun getProcessed(messageIds: List<ChatMessageId>): Set<ChatMessageId> = withContext(coroutineDispatchers.io) {
        dao.getProcessedIds(messageIds).toSet()
    }

    override suspend fun markReceived(messageIds: List<ChatMessageId>) = withContext(coroutineDispatchers.io) {
        dao.insertReceived(messageIds.map(::ReceivedChatMessageLocal))
    }

    override suspend fun getReceived(messageIds: List<ChatMessageId>): Set<ChatMessageId> = withContext(coroutineDispatchers.io) {
        dao.getReceivedIds(messageIds).toSet()
    }
}
