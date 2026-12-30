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
import io.paritytech.polkadotapp.common.utils.coerceToUnit
import io.paritytech.polkadotapp.common.utils.flatMap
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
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
    private val contactLocks = ConcurrentHashMap<AccountId, Mutex>()
    private val retries = IncomingMessageRetries()

    /**
     * Returns once every message is stored and handled, or given up on after a few attempts. Throws when some of them
     * have to be delivered again; the others are not handled twice.
     */
    suspend fun processRaw(
        contactAccountId: AccountId,
        rawMessages: List<EncodedMessage>,
        placement: ChatMessagePlacement,
    ) {
        // Both sessions of a contact, and its compacted batches, may bring the same message at the same time.
        contactLocks.getOrPut(contactAccountId) { Mutex() }.withLock {
            processInOrder(contactAccountId, rawMessages, placement)
        }
    }

    private suspend fun processInOrder(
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

        val parsedMessages = parse(contactAccountId, chatMessages)
        val storedIds = chatMessageRepository.getMessageStatuses(parsedMessages.map { it.id }).keys
        val messages = parsedMessages.withoutDeleted(storedIds)
        if (messages.isEmpty()) return

        retries.awaitNotice(messages.map { it.id } - storedIds)
        val unsaved = save(messages, placement)
        val failures = unsaved.toMutableMap()

        if (messages.any { it.content is ChatMessage.Content.CompactionCommit }) {
            compactionExpansionStarter.startExpansion()
        }

        val processedIds = processedChatMessageRepository.getProcessed(messages.map { it.id })
        messages.filterNot { it.id in unsaved }.forEach { message ->
            handle(contact, message, isProcessed = message.id in processedIds).onFailure { failures[message.id] = it }
        }

        val (abandoned, toRetry) = failures.entries.partition { (messageId, _) -> retries.isLastAttempt(messageId) }
        abandoned.forEach { (messageId, error) -> abandon(messageId, error) }

        val finished = messages.filterNot { message -> toRetry.any { it.key == message.id } }
        processedChatMessageRepository.markReceived(finished.map { it.id })
        finished.forEach { retries.forgetAttempts(it.id) }

        notifyNew(contact, finished.filterNot { it.id in unsaved })
        toRetry.firstOrNull()?.let { (messageId, error) -> throw IllegalStateException("$messageId has to be delivered again", error) }
    }

    private suspend fun parse(contactAccountId: AccountId, rawMessages: List<EncodedMessage>): List<ChatMessage> {
        return rawMessages.mapNotNull { encodedMessage ->
            encodedMessage.toChatMessageOrUnsupported(
                authorAccountId = contactAccountId,
                contactAccountId = contactAccountId,
                messageStatus = ChatMessage.Status.NEW
            )
                .logFailure("Dropping an undecodable incoming message of ${encodedMessage.size} bytes")
                .getOrNull()
        }.filterNot { message ->
            runCancellableCatching { chatMessageRepository.isTakenByAnother(message.id, message.chatId, message.origin) }
                .getOrDefault(false)
                .also { if (it) Timber.w("Dropping ${message.id}: the id belongs to another message") }
        }.distinctBy { it.id }
    }

    /** What was received once and is no longer here was deleted, with its chat or by its timer. */
    private suspend fun List<ChatMessage>.withoutDeleted(storedIds: Set<ChatMessageId>): List<ChatMessage> {
        val receivedIds = processedChatMessageRepository.getReceived(map { it.id })
        return filter { it.id in storedIds || it.id !in receivedIds || it.content.setsUpChat() }
    }

    // A chat that is opened again after being deleted starts from these, which may still be the ones on the network.
    private fun ChatMessage.Content.setsUpChat(): Boolean = this is ChatMessage.Content.ChatRequest ||
        this is ChatMessage.Content.ChatAccepted ||
        this is ChatMessage.Content.DeviceChatAccepted ||
        this is ChatMessage.Content.DeviceAdded ||
        this is ChatMessage.Content.DeviceRemoved ||
        this is ChatMessage.Content.Token

    /** Returns what could not be saved. One message that cannot be stored must not take the rest of its batch with it. */
    private suspend fun save(messages: List<ChatMessage>, placement: ChatMessagePlacement): Map<ChatMessageId, Throwable> {
        val saved = runCancellableCatching { chatEngine.saveMessages(messages, ChatMessageSaveConflictStrategy.IGNORE, placement) }
            .logFailure("Failed to save ${messages.size} incoming messages together")
        if (saved.isSuccess) return emptyMap()

        return buildMap {
            messages.forEach { message ->
                runCancellableCatching { chatEngine.saveMessages(listOf(message), ChatMessageSaveConflictStrategy.IGNORE, placement) }
                    .logFailure("Failed to save ${message.id}")
                    .onFailure { put(message.id, it) }
            }
        }
    }

    private suspend fun handle(contact: Contact, message: ChatMessage, isProcessed: Boolean): Result<Unit> {
        val name = "${message.id} (${message.content::class.simpleName})"
        return when {
            messageLifecycle.isTombstoned(message) -> {
                Timber.i("Skipping $name - deleted")
                Result.success(Unit)
            }

            message.content is ChatMessage.Content.DataChannelOffer -> ringOnce(contact, message)

            isProcessed -> {
                Timber.i("Skipping $name - already processed")
                Result.success(Unit)
            }

            else -> {
                Timber.i("Processing $name")
                dispatch(contact, message).flatMap { markProcessed(message.id) }
            }
        }
    }

    // Claimed first, unlike everything else: the push of the same call may be ringing right now.
    private suspend fun ringOnce(contact: Contact, offer: ChatMessage): Result<Unit> =
        runCancellableCatching { processedChatMessageRepository.tryMarkProcessed(offer.id) }
            .onSuccess { isClaimed -> if (isClaimed) dispatch(contact, offer) else retries.forgetNotice(offer.id) }
            .coerceToUnit()

    private suspend fun markProcessed(messageId: ChatMessageId): Result<Unit> =
        runCancellableCatching { processedChatMessageRepository.tryMarkProcessed(messageId) }.coerceToUnit()

    private suspend fun abandon(messageId: ChatMessageId, error: Throwable) {
        Timber.w(error, "Giving up on $messageId")
        if (isStored(messageId)) markProcessed(messageId).logFailure("Failed to mark $messageId processed")
    }

    private suspend fun notifyNew(contact: Contact, messages: List<ChatMessage>) {
        val newlyReceived = messages.filter { retries.isAwaitingNotice(it.id) && !messageLifecycle.isTombstoned(it) }
        runCancellableCatching { incomingNotifier.get().notifyReceivedInSession(contact, newlyReceived) }
            .onFailure { Timber.w(it, "Failed to notify session messages") }
        messages.forEach { retries.forgetNotice(it.id) }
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

    private suspend fun dispatch(contact: Contact, chatMessage: ChatMessage): Result<Unit> =
        runCancellableCatching { dispatchContent(contact, chatMessage) }
            .flatMap { dispatchGroupEnvelope(contact, chatMessage) }
            .logFailure(
                "Failed to process message ${chatMessage.id} " +
                    "(content=${chatMessage.content::class.simpleName}, status=${chatMessage.status})"
            )

    private suspend fun dispatchGroupEnvelope(contact: Contact, chatMessage: ChatMessage): Result<Unit> {
        val envelope = (chatMessage.content as? ChatMessage.Content.Text)
            ?.takeIf { chatMessage.origin is ChatMessageOrigin.Contact }
            ?.let { SayLoGroupEnvelope.parse(it.text) }
            ?: return Result.success(Unit)

        peerStore.onSeen(contact.accountId, mark = null)
        return groupService.onEnvelopeReceived(contact, chatMessage, envelope)
    }

    private suspend fun dispatchContent(contact: Contact, chatMessage: ChatMessage) {
        val contactAccountId = contact.accountId
        val chatId = ChatId.fromContact(contactAccountId)
        val isAlreadyQueued = chatMessage.content is ChatMessage.Content.RichText && fileDownloadRepository.isQueued(chatMessage.id)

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

        chatMessage.onTokenContent { content ->
            Timber.d("dispatch: received Token message from ${contact.username}, isVoIP=${content.isVoIP}, os=${content.operatingSystem}")
            if (content.isVoIP) {
                contactsRepository.updateContactVoipPushToken(contactAccountId, content.token)
            } else {
                contactsRepository.updateContactPushToken(contactAccountId, content.token, content.operatingSystem)
            }
        }.onReacted {
            if (!isStored(it.messageId)) return@onReacted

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
            if (!isDeletion && isStored(editedContent.messageId)) {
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
            // Its file may already be here, and the place it came from empty.
            if (isAlreadyQueued) return@onAttachment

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
    }

    // Without its message, a reaction or an edit has nowhere to be stored.
    private suspend fun isStored(messageId: ChatMessageId): Boolean =
        chatMessageRepository.getMessageStatuses(listOf(messageId)).isNotEmpty()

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
