package io.paritytech.polkadotapp.feature_chats_impl.domain.interactors

import io.paritytech.polkadotapp.feature_chats_impl.domain.lifecycle.SayLoMessageLifecycle
import io.paritytech.polkadotapp.feature_chats_impl.domain.profile.SayLoMessageMeta
import io.paritytech.polkadotapp.feature_chats_impl.domain.lifecycle.isTakenByAnother
import io.paritytech.polkadotapp.chains.multiNetwork.ChainRegistry
import io.paritytech.polkadotapp.chains.multiNetwork.KnownChains
import io.paritytech.polkadotapp.common.domain.model.AccountId
import io.paritytech.polkadotapp.common.utils.logFailure
import io.paritytech.polkadotapp.feature_account_api.data.repository.AccountRepository
import io.paritytech.polkadotapp.feature_chats_api.domain.interactors.ApplyRemoteChatMessageUseCase
import io.paritytech.polkadotapp.feature_chats_api.domain.interactors.ApplyRemoteChatMessageUseCase.MessageForSync
import io.paritytech.polkadotapp.feature_chats_api.domain.interactors.ApplyRemoteChatMessageUseCase.MessagePageForSync
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatId
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessage
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageOrigin
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageReaction
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageSyncCursor
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatVariant
import io.paritytech.polkadotapp.feature_chats_api.domain.model.SyncedMessagePlacement
import io.paritytech.polkadotapp.feature_chats_api.domain.model.onEdited
import io.paritytech.polkadotapp.feature_chats_api.domain.model.onReacted
import io.paritytech.polkadotapp.feature_chats_api.domain.model.onReactionRemoved
import io.paritytech.polkadotapp.feature_chats_api.domain.model.onTokenContent
import io.paritytech.polkadotapp.feature_chats_impl.data.model.toChatMessageOrUnsupported
import io.paritytech.polkadotapp.feature_chats_impl.data.model.toEncodedMessage
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.AlwaysFailCustomContentDecoder
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ChatMessageRepository
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ContactsRepository
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ProcessedChatMessageRepository
import io.paritytech.polkadotapp.feature_chats_impl.domain.ChatEngine
import io.paritytech.polkadotapp.feature_chats_impl.domain.ChatMessageSaveConflictStrategy
import io.paritytech.polkadotapp.feature_chats_impl.domain.lifecycle.SayLoMessageDeletion
import io.paritytech.polkadotapp.feature_chats_impl.domain.toChatMessagePlacement
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import kotlin.time.Instant

class RealApplyRemoteChatMessageUseCase @Inject constructor(
    private val chatMessageRepository: ChatMessageRepository,
    private val contactsRepository: ContactsRepository,
    private val chatEngine: ChatEngine,
    private val accountRepository: AccountRepository,
    private val chainRegistry: ChainRegistry,
    private val knownChains: KnownChains,
    private val processedChatMessageRepository: ProcessedChatMessageRepository,
    private val messageDeletion: SayLoMessageDeletion,
    private val messageLifecycle: SayLoMessageLifecycle,
) : ApplyRemoteChatMessageUseCase {
    // Sync transports bytes; Custom renderers aren't needed here.
    private val customContentDecoder = AlwaysFailCustomContentDecoder()

    override suspend fun apply(message: MessageForSync, placement: SyncedMessagePlacement) {
        val chatMessage = decode(message) ?: return

        val isSavedAsNew = chatEngine.saveMessage(
            chatMessage,
            ChatMessageSaveConflictStrategy.IGNORE,
            placement.toChatMessagePlacement(senderOrder = message.order),
            isFromSync = true,
        )

        if (isSavedAsNew) {
            chatMessage.sayLoMeta()?.let { messageLifecycle.track(chatMessage, it, incoming = !message.isOutgoing) }
        } else {
            chatMessageRepository.updateMessageStatus(chatMessage.id, message.status)
        }

        val mustProcess = processedChatMessageRepository.tryMarkProcessed(chatMessage.id)
        if (mustProcess) {
            processChatMessages(message.peerAccountId, message.isOutgoing, chatMessage)
        }
    }

    private fun ChatMessage.sayLoMeta(): Map<String, String>? = when (val content = content) {
        is ChatMessage.Content.Text -> SayLoMessageMeta.extract(content.text)
        is ChatMessage.Content.RichText -> content.text?.let(SayLoMessageMeta::extract)
        else -> null
    }

    /**
     * Restores a message from a backup. What this phone already has is newer than the backup, so it is left alone.
     * A message that was still waiting to go out comes back as failed: a restore must not send anything by itself.
     */
    suspend fun applyIfMissing(message: MessageForSync, placement: SyncedMessagePlacement) {
        val decoded = decode(message) ?: return
        if (chatMessageRepository.getMessageStatuses(listOf(decoded.id)).isNotEmpty()) return

        val wasWaitingToBeSent = message.isOutgoing && decoded.status == ChatMessage.Status.PROCESSING
        val chatMessage = if (wasWaitingToBeSent) decoded.copy(status = ChatMessage.Status.DELIVERY_FAILED) else decoded

        val isSaved = chatEngine.saveMessage(
            chatMessage,
            ChatMessageSaveConflictStrategy.IGNORE,
            placement.toChatMessagePlacement(senderOrder = message.order),
            isFromSync = true,
        )

        if (isSaved && processedChatMessageRepository.tryMarkProcessed(chatMessage.id)) {
            processChatMessages(message.peerAccountId, message.isOutgoing, chatMessage)
        }
    }

    private suspend fun decode(message: MessageForSync): ChatMessage? {
        return message.encoded.toChatMessageOrUnsupported(
            authorAccountId = if (message.isOutgoing) ourAccountId() else message.peerAccountId,
            contactAccountId = message.peerAccountId,
            messageStatus = message.status,
        )
            .logFailure("ApplyRemoteChatMessageUseCase: failed to decode remote/synced message; dropping")
            .getOrNull()
    }

    private suspend fun processChatMessages(
        peerAccountId: AccountId,
        isOutgoing: Boolean,
        chatMessage: ChatMessage
    ) {
        val chatId = ChatId.fromContact(peerAccountId)
        chatMessage
            .onEdited { edited ->
                if (chatMessageRepository.isTakenByAnother(edited.messageId, chatId, chatMessage.origin)) return@onEdited

                if (!messageDeletion.onEditReceived(chatId, edited, chatMessage.origin)) {
                    chatEngine.saveRevision(
                        messageId = edited.messageId,
                        content = edited.content,
                        chatId = chatId,
                        timestamp = chatMessage.timestamp,
                    )
                }
            }
            .onReacted { reacted ->
                chatMessageRepository.addReaction(
                    reaction = ChatMessageReaction(
                        messageId = reacted.messageId,
                        content = reacted.content,
                        origin = chatMessage.origin,
                        timestamp = chatMessage.timestamp,
                    ),
                    chatId = chatId,
                )
            }
            .onReactionRemoved { removed ->
                chatMessageRepository.removeMessageReaction(
                    reaction = ChatMessageReaction(
                        messageId = removed.messageId,
                        content = removed.content,
                        origin = chatMessage.origin,
                        timestamp = chatMessage.timestamp,
                    ),
                    chatId = chatId,
                )
            }
            .onTokenContent { token ->
                if (!isOutgoing) {
                    if (token.isVoIP) {
                        contactsRepository.updateContactVoipPushToken(peerAccountId, token.token)
                    } else {
                        contactsRepository.updateContactPushToken(peerAccountId, token.token, token.operatingSystem)
                    }
                }
            }
    }

    override fun observeLocalMessageChanges(): Flow<Unit> = chatEngine.observeMessagesChanged()

    override suspend fun getMessagesUpdatedAfter(after: Instant): List<MessageForSync> {
        return chatMessageRepository.getMessagesUpdatedAfter(after, customContentDecoder)
            .mapNotNull { it.toMessageForSync(order = it.timestamp) }
    }

    override suspend fun getMessagePageForSync(
        updatedAfter: Instant,
        updatedUpTo: Instant?,
        after: ChatMessageSyncCursor?,
        limit: Int,
    ): MessagePageForSync = getMessagePage(updatedAfter, updatedUpTo, after, limit, isIncluded = { true })

    suspend fun getMessagePage(
        updatedAfter: Instant,
        updatedUpTo: Instant?,
        after: ChatMessageSyncCursor?,
        limit: Int,
        isIncluded: (ChatMessage) -> Boolean,
    ): MessagePageForSync {
        val messages = chatMessageRepository.getMessagesUpdatedInRange(updatedAfter, updatedUpTo, after, limit, customContentDecoder)
        val nextCursor = messages.lastOrNull()
            ?.takeIf { messages.size == limit }
            ?.let { ChatMessageSyncCursor(sortOrder = it.sortOrder, timestamp = it.message.timestamp, messageId = it.message.id) }

        return MessagePageForSync(messages.filter { isIncluded(it.message) }.mapNotNull { it.message.toMessageForSync(order = it.sortOrder) }, nextCursor)
    }

    override suspend fun countMessagesForSync(updatedAfter: Instant, updatedUpTo: Instant?): Int {
        return chatMessageRepository.countMessagesUpdatedInRange(updatedAfter, updatedUpTo)
    }

    private fun ChatMessage.toMessageForSync(order: Long): MessageForSync? {
        val syncable = toSyncableMessage() ?: return null
        val contact = syncable.chatId.chatVariant() as? ChatVariant.Contact ?: return null

        return syncable.toEncodedMessage()
            .map { encoded ->
                MessageForSync(
                    encoded = encoded,
                    peerAccountId = contact.contactAccountId,
                    isOutgoing = syncable.origin is ChatMessageOrigin.User,
                    status = syncable.status,
                    order = order,
                )
            }
            .logFailure("RealApplyRemoteChatMessageUseCase: failed to map message $id for sync")
            .getOrNull()
    }

    private fun ChatMessage.toSyncableMessage(): ChatMessage? = when (val content = content) {
        is ChatMessage.Content.ChatRequest -> content.welcome?.let { this.copy(content = it) }
        else -> this
    }

    private suspend fun ourAccountId(): AccountId {
        return accountRepository.getWalletAccount().accountIdIn(chainRegistry.getChain(knownChains.people))
    }
}
