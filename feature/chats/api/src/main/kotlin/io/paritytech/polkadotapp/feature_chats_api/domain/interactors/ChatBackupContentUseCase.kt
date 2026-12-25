package io.paritytech.polkadotapp.feature_chats_api.domain.interactors

import io.paritytech.polkadotapp.common.domain.model.AccountId
import io.paritytech.polkadotapp.feature_chats_api.domain.interactors.ApplyRemoteChatMessageUseCase.MessageForSync
import io.paritytech.polkadotapp.feature_chats_api.domain.interactors.ApplyRemoteChatMessageUseCase.MessagePageForSync
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageSyncCursor
import io.paritytech.polkadotapp.feature_chats_api.domain.model.SyncedMessagePlacement
import kotlinx.coroutines.flow.Flow

/** The chat side of a SayLo backup file: messages one page at a time, plus groups, names, timers and hidden chats. */
interface ChatBackupContentUseCase {
    fun isChatIncluded(contactAccountId: AccountId, includeHidden: Boolean): Boolean

    /** Disappearing and view-once messages are left out. */
    suspend fun getMessagePage(after: ChatMessageSyncCursor?, limit: Int, includeHidden: Boolean): MessagePageForSync

    /** Adds the message only when this phone does not have it yet. */
    suspend fun restoreMessage(message: MessageForSync, placement: SyncedMessagePlacement)

    /** Opaque records, to be given back to [importLocalState] in the same order. */
    fun exportLocalState(includeHidden: Boolean): Flow<ByteArray>

    suspend fun importLocalState(record: ByteArray)
}
