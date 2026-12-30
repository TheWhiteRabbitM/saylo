package io.paritytech.polkadotapp.feature_chats_impl.domain.sessions

import io.paritytech.polkadotapp.feature_chats_impl.domain.lifecycle.isTakenByAnother
import io.paritytech.polkadotapp.feature_chats_impl.domain.profile.SayLoPeerStore
import io.paritytech.polkadotapp.feature_chats_impl.domain.profile.SayLoPhotoMessage
import io.paritytech.polkadotapp.feature_chats_impl.domain.profile.SayLoPhotoStore
import io.paritytech.polkadotapp.feature_chats_impl.data.notifications.ChatPushNotificationHandler
import dagger.Lazy
import io.paritytech.polkadotapp.feature_chats_impl.domain.lifecycle.SayLoMessageDeletion
import io.paritytech.polkadotapp.feature_chats_impl.domain.lifecycle.SayLoMessageLifecycle
import io.paritytech.polkadotapp.feature_chats_impl.domain.profile.SayLoMessageMeta
import io.paritytech.polkadotapp.feature_chats_impl.domain.profile.SayLoNicknameStore
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.SayLoGroupService
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.SayLoGroupEnvelope
import io.paritytech.polkadotapp.common.domain.model.AccountId
import io.paritytech.polkadotapp.common.domain.model.Timestamp
import io.paritytech.polkadotapp.common.utils.logFailure
import io.paritytech.polkadotapp.feature_calls_api.domain.CallController
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatId
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessage
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageId
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageOrigin
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageReaction
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageReactionContent
import io.paritytech.polkadotapp.feature_chats_api.domain.model.Contact
import io.paritytech.polkadotapp.feature_chats_api.domain.model.onAttachment
import io.paritytech.polkadotapp.feature_chats_api.domain.model.onContactAdded
import io.paritytech.polkadotapp.feature_chats_api.domain.model.onDataChannelOffer
import io.paritytech.polkadotapp.feature_chats_api.domain.model.onEdited
import io.paritytech.polkadotapp.feature_chats_api.domain.model.onLeftChat
import io.paritytech.polkadotapp.feature_chats_api.domain.model.onReacted
import io.paritytech.polkadotapp.feature_chats_api.domain.model.onReactionRemoved
import io.paritytech.polkadotapp.feature_chats_api.domain.model.onTokenContent
import io.paritytech.polkadotapp.feature_chats_api.domain.username.FallbackUsernameGenerator
import io.paritytech.polkadotapp.feature_chats_impl.data.hop.compaction.CompactionExpansionStarter
import io.paritytech.polkadotapp.feature_chats_impl.data.hop.download.FileDownloadStarter
import io.paritytech.polkadotapp.feature_chats_impl.data.model.partitionTransient
import io.paritytech.polkadotapp.feature_chats_impl.data.model.toChatMessageOrUnsupported
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ChatMessageRepository
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ContactsRepository
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.FileDownloadRepository
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ProcessedChatMessageRepository
import io.paritytech.polkadotapp.feature_chats_impl.domain.ChatEngine
import io.paritytech.polkadotapp.feature_chats_impl.domain.calls.isTooOldToRing
import io.paritytech.polkadotapp.feature_chats_impl.domain.ChatMessagePlacement
import io.paritytech.polkadotapp.feature_chats_impl.domain.ChatMessageSaveConflictStrategy
import io.paritytech.polkadotapp.feature_chats_impl.domain.hop.FileDownload
import io.paritytech.polkadotapp.feature_chats_impl.domain.sessions.signer.ContactChatSigners
import io.paritytech.polkadotapp.feature_statement_store_api.domain.models.EncodedMessage
import io.paritytech.polkadotapp.common.utils.runCancellableCatching
import timber.log.Timber
import javax.inject.Inject

class IncomingChatMessageProcessor @Inject internal constructor(
    private val chatEngine: ChatEngine,
    private val processedChatMessageRepository: ProcessedChatMessageRepository,
    private val contactsRepository: ContactsRepository,
    private val chatMessageRepository: ChatMessageRepository,
    private val callController: CallController,
    private val fileDownloadRepository: FileDownloadRepository,
    private val fileDownloadStarter: FileDownloadStarter,
    private val compactionExpansionStarter: CompactionExpansionStarter,
    private val fallbackUsernameGenerator: FallbackUsernameGenerator,
    private val chatSigners: ContactChatSigners,
    private val transientMessageProcessor: TransientMessageProcessor,
    private val groupService: SayLoGroupService,
    private val nicknameStore: SayLoNicknameStore,
    private val peerStore: SayLoPeerStore,
    private val photoStore: SayLoPhotoStore,
    private val messageLifecycle: SayLoMessageLifecycle,
    private val messageDeletion: SayLoMessageDeletion,
    private val incomingNotifier: Lazy<ChatPushNotificationHandler>,
) {
    suspend fun processRaw(
        contactAccountId: AccountId,
        rawMessages: List<EncodedMessage>,
        placement: ChatMessagePlacement,
    ) {
        val contact = contactsRepository.getContact(contactAccountId)
        if (contact == null) {
            Timber.w("Dropping ${rawMessages.size} incoming messages: no contact for $contactAccountId")
            return
        }

        val (transientMessages, chatMessages) = rawMessages.partitionTransient()
        transientMessageProcessor.processReceived(contact, transientMessages)

        val parsedMessages = chatMessages.mapNotNull { encodedMessage ->
            encodedMessage.toChatMessageOrUnsupported(
                authorAccountId = contactAccountId,
                contactAccountId = contactAccountId,
                messageStatus = ChatMessage.Status.NEW
            )
                .logFailure("Dropping an undecodable incoming message of ${encodedMessage.size} bytes")
                .getOrNull()
        }.filterNot { message ->
            chatMessageRepository.isTakenByAnother(message.id, message.chatId, message.origin)
                .also { if (it) Timber.w("Dropping ${message.id}: the id belongs to another message") }
        }

        val messageIds = parsedMessages.map { it.id }
        val alreadyStored = chatMessageRepository.getMessageStatuses(messageIds).keys

        chatEngine.saveMessages(parsedMessages, ChatMessageSaveConflictStrategy.IGNORE, placement)

        if (parsedMessages.any { it.content is ChatMessage.Content.CompactionCommit }) {
            compactionExpansionStarter.startExpansion()
        }

        val claimedIds = processedChatMessageRepository.tryMarkProcessed(messageIds)

        parsedMessages.forEach { message ->
            if (messageLifecycle.isTombstoned(message)) {
                Timber.i("Skipping ${message.id} - deleted")
            } else if (message.id in claimedIds) {
                Timber.i("Processing ${message.id} ${message.content::class.simpleName}")
                dispatch(contact, message)
            } else {
                Timber.i("Skipping ${message.id} (${message.content::class.simpleName}) - already processed")
            }
        }

        val newlyReceived = parsedMessages.filter { it.id in claimedIds && it.id !in alreadyStored && !messageLifecycle.isTombstoned(it) }
        runCatching { incomingNotifier.get().notifyReceivedInSession(contact, newlyReceived) }
            .onFailure { Timber.w(it, "Failed to notify session messages") }
    }

    suspend fun processParsed(contactAccountId: AccountId, message: ChatMessage) {
        val contact = contactsRepository.getContact(contactAccountId)
        if (contact == null) {
            Timber.w("Dropping parsed message ${message.id}: no contact for $contactAccountId")
            return
        }

        if (message.content is ChatMessage.Content.CompactionCommit) {
            compactionExpansionStarter.startExpansion()
        }

        dispatch(contact, message)
    }

    private suspend fun dispatch(contact: Contact, chatMessage: ChatMessage) = runCatching {
        val contactAccountId = contact.accountId
        val chatId = ChatId.fromContact(contactAccountId)

        val incomingText = (chatMessage.content as? ChatMessage.Content.Text)
            ?.takeIf { chatMessage.origin is ChatMessageOrigin.Contact }
            ?.text
        val incomingCaption = (chatMessage.content as? ChatMessage.Content.RichText)
            ?.takeIf { chatMessage.origin is ChatMessageOrigin.Contact }
            ?.text
        (incomingText ?: incomingCaption)?.let(SayLoMessageMeta::extract)?.let { meta ->
            val mark = meta[SayLoMessageMeta.SENT_WITH_SAYLO]
            peerStore.onSeen(contactAccountId, mark)
            if (mark == SayLoPeerStore.MARK_HELLO) photoStore.forgetAnnounced(contactAccountId)
            meta[SayLoMessageMeta.NICKNAME]?.let { nicknameStore.onNicknameReceived(contactAccountId, it) }
            messageLifecycle.track(chatMessage, meta, incoming = true)
        }
        incomingText?.let(SayLoPhotoMessage::parse)?.let { photo ->
            peerStore.onSeen(contactAccountId, mark = null)
            // A full disk must not stop the messages that follow.
            runCancellableCatching { photoStore.onPhotoReceived(contactAccountId, photo) }
                .onFailure { Timber.w(it, "Profile photo not saved") }
        }
        incomingText?.let(SayLoGroupEnvelope::parse)
            ?.let { envelope ->
                peerStore.onSeen(contactAccountId, mark = null)
                groupService.onEnvelopeReceived(contact, chatMessage, envelope)
            }

        chatMessage.onTokenContent { content ->
            Timber.d("dispatch: received Token message from ${contact.username}, isVoIP=${content.isVoIP}, os=${content.operatingSystem}")
            if (content.isVoIP) {
                contactsRepository.updateContactVoipPushToken(contactAccountId, content.token)
            } else {
                contactsRepository.updateContactPushToken(contactAccountId, content.token, content.operatingSystem)
            }
        }.onReacted {
            val reaction = createChatMessageReaction(contactAccountId, it.messageId, it.content, chatMessage.timestamp)
            chatMessageRepository.addReaction(reaction, chatId)
        }.onReactionRemoved {
            val reaction = createChatMessageReaction(contactAccountId, it.messageId, it.content, chatMessage.timestamp)
            chatMessageRepository.removeMessageReaction(reaction, chatId)
        }.onLeftChat {
            // Ignore a stale LEFT_CHAT from a prior session (reused topic) that predates this re-add.
            if (chatMessage.timestamp >= contact.addedAt.toEpochMilliseconds()) {
                markPeerLeft(contactAccountId)
                callController.endCallLocally(chatId)
            }
        }.onContactAdded {
            contactsRepository.setPeerLeft(contactAccountId, false)
        }.onEdited { editedContent ->
            val editor = ChatMessageOrigin.Contact(contactAccountId)
            if (chatMessageRepository.isTakenByAnother(editedContent.messageId, chatId, editor)) return@onEdited

            val isDeletion = messageDeletion.onEditReceived(chatId, editedContent, editor)
            if (!isDeletion) {
                chatEngine.saveRevision(
                    messageId = editedContent.messageId,
                    content = editedContent.content,
                    chatId = chatId,
                    timestamp = chatMessage.timestamp
                )
            }
        }.onDataChannelOffer { offer ->
            if (chatMessage.isTooOldToRing(System.currentTimeMillis())) return@onDataChannelOffer

            callController.initiateIncomingCall(
                chatId = chatId,
                offerId = chatMessage.id,
                callerName = contact.username ?: fallbackUsernameGenerator.generateFromAccountId(contactAccountId),
                withVideo = offer.purpose == ChatMessage.Content.DataChannelOffer.Purpose.VIDEO_CALL
            )
        }.onAttachment { attachment ->
            fileDownloadRepository.addDownloadToQueue(
                FileDownload.new(
                    messageId = chatMessage.id,
                    chatId = chatId,
                    identifier = attachment.identifier,
                    ticket = attachment.ticket,
                    nodeUrl = attachment.nodeUrl,
                    mimeType = attachment.meta.mimeType
                )
            )
            fileDownloadStarter.startDownloading()
        }
    }.logFailure(
        "Failed to process message ${chatMessage.id} " +
            "(content=${chatMessage.content::class.simpleName}, status=${chatMessage.status})"
    )

    private fun createChatMessageReaction(
        contactAccountId: AccountId,
        messageId: ChatMessageId,
        content: ChatMessageReactionContent,
        timestamp: Timestamp
    ): ChatMessageReaction {
        return ChatMessageReaction(
            messageId = messageId,
            content = content,
            origin = ChatMessageOrigin.Contact(contactAccountId),
            timestamp = timestamp
        )
    }

    private suspend fun markPeerLeft(contactAccountId: AccountId) {
        contactsRepository.setPeerLeft(contactAccountId, true)
        chatSigners.release(contactAccountId).logFailure("Failed to release chat signer slot after peer left")
    }
}
