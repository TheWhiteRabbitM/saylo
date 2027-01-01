package io.paritytech.polkadotapp.feature_chats_impl.domain.interactors

import io.paritytech.polkadotapp.feature_chats_impl.domain.telegram.isTelegramChat
import io.paritytech.polkadotapp.feature_chats_impl.domain.telegram.TelegramSender
import io.paritytech.polkadotapp.feature_chats_impl.domain.telegram.TelegramPause
import io.paritytech.polkadotapp.feature_chats_impl.domain.telegram.TelegramChats
import io.paritytech.polkadotapp.feature_chats_impl.utils.isAudio
import io.paritytech.polkadotapp.feature_chats_api.domain.model.Attachment
import io.paritytech.polkadotapp.feature_chats_impl.domain.shareToChat.ForwardedMessages
import io.paritytech.polkadotapp.feature_chats_impl.domain.shareToChat.ForwardedMessage
import io.paritytech.polkadotapp.feature_chats_impl.domain.profile.SayLoFileName
import io.paritytech.polkadotapp.feature_chats_impl.domain.models.GroupClosedReason
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.SayLoGroupStore
import io.paritytech.polkadotapp.feature_chats_impl.domain.scheduled.ScheduledMessage
import io.paritytech.polkadotapp.feature_chats_impl.domain.pinned.SayLoPinnedChats
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.hex
import io.paritytech.polkadotapp.feature_chats_impl.domain.profile.SayLoPeerStore
import io.paritytech.polkadotapp.feature_chats_impl.domain.profile.SayLoPhotoSender
import io.paritytech.polkadotapp.feature_chats_impl.domain.calls.SayLoCallNotice
import kotlinx.coroutines.flow.distinctUntilChanged
import io.paritytech.polkadotapp.feature_chats_impl.domain.sessions.signer.RealContactChatSigners
import io.paritytech.polkadotapp.feature_chats_impl.domain.profile.SayLoNoPushHint
import kotlinx.coroutines.flow.combine
import io.paritytech.polkadotapp.common.domain.privacy.SayLoSessionMode
import io.paritytech.polkadotapp.feature_chats_api.domain.model.privacyKey
import io.paritytech.polkadotapp.feature_account_api.data.repository.AccountRepository
import io.paritytech.polkadotapp.feature_chats_impl.domain.scheduled.SayLoScheduledMessages
import io.paritytech.polkadotapp.feature_chats_impl.domain.security.SayLoSecurityCheck
import io.paritytech.polkadotapp.common.domain.privacy.SayLoPrivacy
import io.paritytech.polkadotapp.feature_chats_impl.domain.profile.SayLoMessageMeta
import io.paritytech.polkadotapp.feature_chats_impl.domain.lifecycle.SayLoMessageDeletion
import io.paritytech.polkadotapp.feature_chats_impl.domain.lifecycle.MessageMark
import io.paritytech.polkadotapp.feature_chats_impl.domain.lifecycle.SayLoMessageLifecycle
import io.paritytech.polkadotapp.feature_chats_impl.domain.lifecycle.ViewOnceInbox
import io.paritytech.polkadotapp.feature_chats_impl.domain.profile.SayLoNicknameStore
import timber.log.Timber
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.SayLoGroupService
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.SayLoGroupsExtension
import android.net.Uri
import io.paritytech.polkadotapp.common.domain.model.AccountId
import io.paritytech.polkadotapp.common.domain.model.Timestamp
import io.paritytech.polkadotapp.common.utils.CoroutineDispatchers
import io.paritytech.polkadotapp.common.utils.InformationSize
import io.paritytech.polkadotapp.common.utils.flatMap
import io.paritytech.polkadotapp.common.utils.flowOf
import io.paritytech.polkadotapp.common.utils.inBackground
import io.paritytech.polkadotapp.common.utils.logFailure
import io.paritytech.polkadotapp.common.utils.mapError
import io.paritytech.polkadotapp.common.utils.runCancellableCatching
import io.paritytech.polkadotapp.database.model.ChatMessageLocal
import io.paritytech.polkadotapp.feature_calls_api.domain.CallController
import io.paritytech.polkadotapp.feature_calls_api.domain.CallStateTracker
import io.paritytech.polkadotapp.feature_chats_api.domain.ContactChatSessionManager
import io.paritytech.polkadotapp.feature_chats_api.domain.interactors.AddContactUseCase
import io.paritytech.polkadotapp.feature_chats_api.domain.middleware.bot.CustomChatFooterRenderer
import io.paritytech.polkadotapp.feature_chats_api.domain.middleware.bot.CustomChatHeaderRenderer
import io.paritytech.polkadotapp.feature_chats_api.domain.middleware.bot.CustomChatMenuRenderer
import io.paritytech.polkadotapp.feature_chats_api.domain.middleware.bot.CustomChatMessageRenderer
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatConfig
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatId
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessage
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessage.Content.CoinagePayment
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageId
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageOrigin
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageReaction
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageReactionContent
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatVariant
import io.paritytech.polkadotapp.feature_chats_api.domain.model.MessageRevision
import io.paritytech.polkadotapp.feature_chats_api.domain.model.OpenChatRequest
import io.paritytech.polkadotapp.feature_chats_api.domain.model.contactOrNull
import io.paritytech.polkadotapp.feature_chats_api.domain.model.onContact
import io.paritytech.polkadotapp.feature_chats_api.domain.model.paymentContentOrNull
import io.paritytech.polkadotapp.feature_chats_api.presentation.model.CustomChatAppearance
import io.paritytech.polkadotapp.feature_chats_impl.data.notifications.ChatNotificationPublisher
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ChatDraftRepository
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ChatMessageRepository
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ChatSeenRepository
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ContactsRepository
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.getContactResult
import io.paritytech.polkadotapp.feature_chats_impl.data.storage.AttachmentFileStorage
import io.paritytech.polkadotapp.feature_chats_impl.data.storage.FileTooLargeException
import io.paritytech.polkadotapp.feature_chats_impl.data.storage.MAX_ATTACHMENT_SIZE
import io.paritytech.polkadotapp.feature_chats_impl.domain.ChatActiveTrackerInternal
import io.paritytech.polkadotapp.feature_chats_impl.domain.ChatEngine
import io.paritytech.polkadotapp.feature_chats_impl.domain.chatDisplay.ChatDisplayGenerator
import io.paritytech.polkadotapp.feature_chats_impl.domain.chatRequest.IncomingChatRequestProcessor
import io.paritytech.polkadotapp.feature_chats_impl.domain.chatRequest.cancel.OutgoingChatRequestCanceller
import io.paritytech.polkadotapp.feature_chats_impl.domain.error.ChatRequestError
import io.paritytech.polkadotapp.feature_chats_impl.domain.error.LeftChatNotSentError
import io.paritytech.polkadotapp.feature_chats_impl.domain.extension.accountIdsByCoinKey
import io.paritytech.polkadotapp.feature_chats_impl.domain.extension.reclaimGroupOf
import io.paritytech.polkadotapp.feature_chats_impl.domain.identitySigning.IdentitySigningConsent
import io.paritytech.polkadotapp.feature_chats_impl.domain.identitySigning.IdentitySigningConsentUseCase
import io.paritytech.polkadotapp.feature_chats_impl.domain.models.ChatDisplay
import io.paritytech.polkadotapp.feature_chats_impl.domain.models.ChatUserInputState
import io.paritytech.polkadotapp.feature_chats_impl.domain.models.InitiateCallResult
import io.paritytech.polkadotapp.feature_chats_impl.domain.models.MessageEditHistoryItem
import io.paritytech.polkadotapp.feature_chats_impl.domain.originDisplay.MessageOriginDisplayResolver
import io.paritytech.polkadotapp.feature_chats_impl.domain.originDisplay.MessageOriginDisplayResolverProvider
import io.paritytech.polkadotapp.feature_chats_impl.domain.sessions.signer.ContactChatSigners
import io.paritytech.polkadotapp.feature_chats_impl.domain.usecase.DeleteLocalChatUseCase
import io.paritytech.polkadotapp.feature_chats_impl.domain.usecase.SendAttachmentMessageUseCase
import io.paritytech.polkadotapp.feature_chats_impl.domain.usecase.SubscribeUserInputStateUseCase
import io.paritytech.polkadotapp.feature_coinage_api.domain.usecase.ReclaimHandedOffCoinsUseCase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime
import kotlinx.coroutines.flow.flowOf as flowOfValue

class ChatFeedInteractor @Inject internal constructor(
    private val groupService: SayLoGroupService,
    private val nicknameStore: SayLoNicknameStore,
    private val peerStore: SayLoPeerStore,
    private val photoSender: SayLoPhotoSender,
    private val messageLifecycle: SayLoMessageLifecycle,
    private val messageDeletion: SayLoMessageDeletion,
    private val privacy: SayLoPrivacy,
    private val pinnedChats: SayLoPinnedChats,
    private val securityCheck: SayLoSecurityCheck,
    private val noPushHint: SayLoNoPushHint,
    private val callNotice: SayLoCallNotice,
    private val realChatSigners: RealContactChatSigners,
    private val scheduledMessages: SayLoScheduledMessages,
    private val groupStore: SayLoGroupStore,
    private val forwardedMessages: ForwardedMessages,
    private val accountRepository: AccountRepository,
    private val chatMessageRepository: ChatMessageRepository,
    private val chatDraftRepository: ChatDraftRepository,
    private val chatSessionManager: ContactChatSessionManager,
    private val chatNotificationPublisher: ChatNotificationPublisher,
    private val chatActiveTracker: ChatActiveTrackerInternal,
    private val chatEngine: ChatEngine,
    private val contactsRepository: ContactsRepository,
    private val coroutineDispatchers: CoroutineDispatchers,
    private val chatDisplayGenerator: ChatDisplayGenerator,
    private val messageOriginDisplayResolverProvider: MessageOriginDisplayResolverProvider,
    private val addContactUseCase: AddContactUseCase,
    private val deleteLocalChat: DeleteLocalChatUseCase,
    private val incomingChatRequestProcessor: IncomingChatRequestProcessor,
    private val callController: CallController,
    private val callStateTracker: CallStateTracker,
    private val attachmentFileStorage: AttachmentFileStorage,
    private val reclaimHandedOffCoinsUseCase: ReclaimHandedOffCoinsUseCase,
    private val chatSigners: ContactChatSigners,
    private val identitySigningConsent: IdentitySigningConsentUseCase,
    private val chatSeenRepository: ChatSeenRepository,
    private val outgoingChatRequestCanceller: OutgoingChatRequestCanceller,
    private val subscribeUserInputStateUseCase: SubscribeUserInputStateUseCase,
    private val sendAttachmentMessageUseCase: SendAttachmentMessageUseCase,
    private val telegramChats: TelegramChats,
    private val telegramSender: TelegramSender,
) {
    fun needsCallNotice(chatId: ChatId): Boolean = !callNotice.isAccepted(chatId)

    fun acceptCallNotice(chatId: ChatId) = callNotice.accept(chatId)

    fun initiateCall(chatId: ChatId, callerName: String, withVideo: Boolean): InitiateCallResult {
        val activeCall = callStateTracker.getActiveCall()

        return when {
            activeCall == null -> {
                callController.initiateCall(chatId, callerName, withVideo)
                InitiateCallResult.DONE
            }

            activeCall.chatId == chatId -> {
                callController.openOngoingCallScreen()
                InitiateCallResult.DONE
            }

            else -> InitiateCallResult.BUSY_IN_ANOTHER_CHAT
        }
    }

    fun subscribeUserInputState(request: OpenChatRequest): Flow<ChatUserInputState> = subscribeUserInputStateUseCase(request)

    fun observeChatDisplay(request: OpenChatRequest): Flow<Result<ChatDisplay>> {
        return when (request) {
            is OpenChatRequest.ExistingChat -> chatEngine.observeChatDisplay(request.chatId)
            is OpenChatRequest.StartChatWithContact -> flowOf { Result.success(getChatDisplay(request)) }
        }.inBackground()
    }

    suspend fun getHeaderRendererForChat(chatId: ChatId): CustomChatHeaderRenderer? =
        chatEngine.getHeaderRendererForChat(chatId)

    fun subscribeChatReactions(chatId: ChatId): Flow<Map<ChatMessageId, List<ChatMessageReaction>>> {
        return chatEngine.subscribeReactions(chatId)
    }

    fun observeMessageOriginDisplayResolver(request: OpenChatRequest): Flow<MessageOriginDisplayResolver> {
        return messageOriginDisplayResolverProvider.observeResolver(request)
    }

    suspend fun addUserReaction(chatId: ChatId, messageId: ChatMessageId, content: ChatMessageReactionContent) {
        val reaction = ChatMessageReaction(
            messageId = messageId,
            content = content,
            origin = ChatMessageOrigin.User,
            timestamp = System.currentTimeMillis()
        )

        chatMessageRepository.addReaction(reaction, chatId)
        if (SayLoGroupsExtension.groupIdOf(chatId) != null) {
            groupService.sendReaction(chatId, messageId, content.emoji, added = true)
            return
        }
        chatEngine.sendUserMessage(
            chatId = chatId,
            content = ChatMessage.Content.Reacted(messageId, content)
        )
    }

    suspend fun removeUserReaction(chatId: ChatId, reaction: ChatMessageReaction) {
        chatMessageRepository.removeMessageReaction(reaction, chatId)
        if (SayLoGroupsExtension.groupIdOf(chatId) != null) {
            groupService.sendReaction(chatId, reaction.messageId, reaction.content.emoji, added = false)
            return
        }
        chatEngine.sendUserMessage(
            chatId = chatId,
            content = ChatMessage.Content.ReactionRemoved(reaction.messageId, reaction.content)
        )
    }

    fun subscribeMessages(chatId: ChatId) = chatEngine.subscribeMessagesFeed(chatId)

    fun subscribePeerSeenOrder(chatId: ChatId): Flow<Long> {
        return when (chatId.chatVariant()) {
            // Telegram does not tell a linked bot what has been read.
            is ChatVariant.Extension -> flowOfValue(if (chatId.isTelegramChat()) 0L else Long.MAX_VALUE)
            is ChatVariant.Contact -> chatSeenRepository.subscribePeerSeenOrder(chatId).inBackground()
        }
    }

    suspend fun sendTextMessage(
        chatId: ChatId,
        text: String,
        replyToMessageId: ChatMessageId?,
        viewOnce: Boolean = false,
    ): Result<Unit> = when {
        isGroup(chatId) -> sendGroupTextMessage(chatId, text, replyToMessageId, viewOnce)
        chatId.isTelegramChat() -> telegramSender.sendText(chatId, text, replyToMessageId)
        else -> runCancellableCatching { sendContactTextMessage(chatId, text, replyToMessageId, viewOnce) }
    }.logFailure("Message not sent")

    private suspend fun sendGroupTextMessage(
        chatId: ChatId,
        text: String,
        replyToMessageId: ChatMessageId?,
        viewOnce: Boolean,
    ): Result<Unit> {
        val vote = text.trim().toIntOrNull()
        if (replyToMessageId != null && vote != null && groupService.isPoll(replyToMessageId)) {
            return groupService.vote(chatId, replyToMessageId, vote - 1)
        }
        val meta = messageLifecycle.outgoingMeta(chatId, viewOnce)
        return groupService.sendText(chatId, SayLoMessageMeta.append(text, meta), replyToMessageId)
            .map { sent -> messageLifecycle.track(sent, meta, incoming = false) }
    }

    private suspend fun sendContactTextMessage(
        chatId: ChatId,
        text: String,
        replyToMessageId: ChatMessageId?,
        viewOnce: Boolean,
    ) {
        identitySigningConsent.reopenIfDeclined(chatId)

        val contactId = (chatId.chatVariant() as? ChatVariant.Contact)?.contactAccountId
        val nickname = contactId?.let(nicknameStore::pendingNickname)
        val sayLoMark = contactId?.let { peerStore.pendingMark(it) }
        val meta = buildMap {
            if (sayLoMark != null) put(SayLoMessageMeta.SENT_WITH_SAYLO, sayLoMark)
            if (nickname != null) put(SayLoMessageMeta.NICKNAME, nickname)
            putAll(messageLifecycle.outgoingMeta(chatId, viewOnce))
        }

        val content = ChatMessage.Content.Text(SayLoMessageMeta.append(text, meta))
        val sent = chatEngine.sendUserMessage(
            chatId = chatId,
            content = content,
            replyToMessageId = replyToMessageId
        )
        messageLifecycle.track(sent, meta, incoming = false)
        if (contactId != null && nickname != null) nicknameStore.markAnnounced(contactId)
        if (contactId != null && sayLoMark != null) peerStore.markAnnounced(contactId)
        if (contactId != null) photoSender.sendPending(contactId)
    }

    /** Whether the other person has been seen using SayLo; null when the chat is not with one person. */
    fun observePeerUsesSayLo(chatId: ChatId): Flow<Boolean?> {
        val contactId = (chatId.chatVariant() as? ChatVariant.Contact)?.contactAccountId ?: return flowOf { null }
        return peerStore.observe().map { contactId.hex() in it }
    }

    fun disappearingTimer(chatId: ChatId): Int = messageLifecycle.timerOf(chatId)

    fun setDisappearingTimer(chatId: ChatId, seconds: Int) = messageLifecycle.setTimerByUser(chatId, seconds)

    fun onChatClosed(chatId: ChatId) = messageLifecycle.onChatClosed(chatId)

    suspend fun openViewOnce(chatId: ChatId, messageId: ChatMessageId) {
        val text = (chatEngine.findMessage(chatId, messageId)?.content as? ChatMessage.Content.Text)?.text.orEmpty()
        messageLifecycle.openViewOnce(messageId, ViewOnceInbox.visibleFor(SayLoMessageMeta.strip(text).length))
    }

    fun isChatHidden(chatId: ChatId): Boolean =
        privacy.mode.value == SayLoSessionMode.REVEALED && chatId.privacyKey() in privacy.hiddenChats.value

    /** Hidden chats come back only with their own PIN, so there must be one first. */
    fun hasHiddenChatsPin(): Boolean = privacy.currentShownSettings().hasHiddenPin

    /** Suspends until the chat must not be on screen (hidden, or panic mode), e.g. when opened from a notification. */
    suspend fun awaitChatForbidden(chatId: ChatId) {
        combine(privacy.mode, privacy.hiddenChats) { mode, hidden ->
            mode != SayLoSessionMode.LOCKED && !privacy.isChatVisible(chatId.privacyKey(), mode, hidden)
        }.first { it }
    }

    fun setChatHidden(chatId: ChatId, hidden: Boolean) = privacy.setHidden(chatId.privacyKey(), hidden)

    fun isChatPinned(chatId: ChatId): Boolean = pinnedChats.isPinned(chatId)

    fun pinChat(chatId: ChatId): Boolean = pinnedChats.pin(chatId)

    fun unpinChat(chatId: ChatId) = pinnedChats.unpin(chatId)

    suspend fun securityCode(chatId: ChatId): Pair<String, Boolean>? {
        val contactId = (chatId.chatVariant() as? ChatVariant.Contact)?.contactAccountId ?: return null
        val contact = contactsRepository.getContact(contactId) ?: return null
        val ourAccountId = accountRepository.getWalletAccount().defaultAccountId()
        return securityCheck.code(contact, ourAccountId) to securityCheck.isVerified(contact)
    }

    suspend fun setSecurityVerified(chatId: ChatId, verified: Boolean) {
        val contactId = (chatId.chatVariant() as? ChatVariant.Contact)?.contactAccountId ?: return
        val contact = contactsRepository.getContact(contactId) ?: return
        securityCheck.setVerified(contact, verified)
    }

    suspend fun createPoll(chatId: ChatId, question: String, options: List<String>): Result<Unit> =
        groupService.createPoll(chatId, question, options)

    fun scheduleTextMessage(chatId: ChatId, text: String, sendAt: Long, replyToMessageId: ChatMessageId?) =
        scheduledMessages.schedule(chatId, text, sendAt, replyToMessageId)

    fun scheduledMessagesOf(chatId: ChatId): List<ScheduledMessage> = scheduledMessages.of(chatId)

    /** Opens the way to another chat for a message of this one; null when there is nothing left of it to send. */
    suspend fun prepareForward(chatId: ChatId, messageId: ChatMessageId, text: String?): ForwardedMessage? {
        val content = chatEngine.findMessage(chatId, messageId)?.content
        val attachment = (content as? ChatMessage.Content.RichText)?.attachments?.firstOrNull()
        val uri = attachment?.uri

        return when {
            attachment != null && uri == null -> null
            attachment == null && text.isNullOrBlank() -> null
            else -> ForwardedMessage(
                text = text?.takeIf { it.isNotBlank() },
                uri = uri,
                mimeType = attachment?.meta?.mimeType,
                fileName = SayLoFileName.ofMessage((content as? ChatMessage.Content.RichText)?.text)
                    ?: (attachment?.meta as? Attachment.Meta.General)?.takeUnless { it.isAudio() }?.fileName,
            )
        }?.also(forwardedMessages::put)
    }

    fun cancelScheduledMessage(id: String) = scheduledMessages.cancel(id)

    /** Null while the group is open, and in chats that are not groups. */
    fun observeGroupClosed(chatId: ChatId): Flow<GroupClosedReason?> {
        val groupId = SayLoGroupsExtension.groupIdOf(chatId) ?: return flowOfValue(null)
        return groupStore.observe().map { groups ->
            val group = groups[groupId]
            when {
                group == null -> null
                group.dissolved -> GroupClosedReason.DISSOLVED
                group.removed -> GroupClosedReason.REMOVED
                else -> null
            }
        }.distinctUntilChanged()
    }

    fun observeTelegramPause(chatId: ChatId): Flow<TelegramPause?> =
        if (chatId.isTelegramChat()) telegramChats.observePause(chatId) else flowOfValue(null)

    fun mayHaveReachedTelegram(messageId: ChatMessageId): Boolean = telegramSender.mayHaveArrived(messageId)

    suspend fun resendToTelegram(chatId: ChatId, messageId: ChatMessageId): Result<Unit> =
        telegramSender.resend(chatId, messageId).logFailure("Telegram message not sent again")

    suspend fun sendAttachmentMessage(
        chatId: ChatId,
        contentUri: Uri,
        mimeType: String,
        fileSize: InformationSize,
        text: String?,
        replyToMessageId: ChatMessageId?,
        viewOnce: Boolean,
        fileName: String? = null,
    ): Result<Unit> = runCancellableCatching {
        if (fileSize > MAX_ATTACHMENT_SIZE) {
            throw FileTooLargeException(fileSize, MAX_ATTACHMENT_SIZE)
        }

        // we have to make a copy since this uri will become unavailable once user closes the app
        // this process is quick, so we can do that right when we received original uri
        val localUri = attachmentFileStorage.copyToLocalStorage(contentUri, mimeType)

        // Whoever provided the file may not have told its size.
        val realSize = if (fileSize > InformationSize.ZERO) fileSize else attachmentFileStorage.sizeOf(localUri)
        if (realSize > MAX_ATTACHMENT_SIZE) throw FileTooLargeException(realSize, MAX_ATTACHMENT_SIZE)

        localUri to realSize
    }.flatMap { (localUri, realSize) ->
        sendStoredAttachment(chatId, localUri, mimeType, realSize, text, replyToMessageId, viewOnce, fileName)
    }

    /** [localUri] must already be in the app's own storage. */
    suspend fun sendStoredAttachment(
        chatId: ChatId,
        localUri: Uri,
        mimeType: String,
        fileSize: InformationSize,
        text: String?,
        replyToMessageId: ChatMessageId?,
        viewOnce: Boolean,
        fileName: String?,
    ): Result<Unit> {
        val nameMeta = fileName?.let(SayLoFileName::forSending)?.let { mapOf(SayLoMessageMeta.FILE_NAME to it) }.orEmpty()
        val meta = messageLifecycle.outgoingMeta(chatId, viewOnce) + nameMeta
        return sendAttachmentMessageUseCase(
            chatId = chatId,
            localUri = localUri,
            mimeType = mimeType,
            fileSize = fileSize,
            text = if (meta.isEmpty()) text else SayLoMessageMeta.append(text.orEmpty(), meta),
            replyToMessageId = replyToMessageId,
        ).map { sent ->
            messageLifecycle.track(sent, meta, incoming = false)
            (chatId.chatVariant() as? ChatVariant.Contact)?.let { photoSender.sendPending(it.contactAccountId) }
            Unit
        }
    }

    suspend fun sendContactRequest(
        request: OpenChatRequest.StartChatWithContact,
        welcomeMessage: String,
    ): Result<Unit> {
        return with(request) {
            addContactUseCase.addContactWithChatRequest(
                contactAccountId = contactAccountId,
                username = username,
                avatar = avatar,
                chatKey = chatKey,
                sharedSecretDerivationDomain = sharedSecretDerivationDomain,
                ourMetaAccountId = ourMetaAccountId,
                origin = origin,
                welcomeMessage = ChatMessage.Content.RichText(welcomeMessage, emptyList())
            )
        }
    }

    suspend fun markMessagesAsReadUpToTimestamp(chatId: ChatId, timestamp: Timestamp) {
        chatMessageRepository.markMessagesAsReadUpToTimestamp(chatId, timestamp)
        chatNotificationPublisher.cancelChatNotification(chatId)
    }

    // Workaround: messages like reactions and edits exist in DB but not in UI models,
    // causing the unread counter to be wrong. Mark them as read directly.
    suspend fun markNonDisplayableMessagesAsRead(chatId: ChatId) {
        val nonDisplayableTypes = listOf(
            ChatMessageLocal.Type.REACTED,
            ChatMessageLocal.Type.REACTION_REMOVED,
            ChatMessageLocal.Type.EDITED,
            ChatMessageLocal.Type.LEFT_CHAT,
        ).map { it.name }
        chatMessageRepository.markMessagesByTypesAsRead(chatId, nonDisplayableTypes)
    }

    suspend fun markMessagesAsRead(messageIds: List<ChatMessageId>) {
        chatMessageRepository.updateMessagesStatus(messageIds, ChatMessage.Status.IS_READ)
    }

    fun setChatActive(chatId: ChatId) {
        chatActiveTracker.setActive(chatId)
        chatNotificationPublisher.cancelChatNotification(chatId)
    }

    fun setChatInactive() {
        chatActiveTracker.clear()
    }

    fun getChatConfig(chatRequest: OpenChatRequest): Flow<ChatConfig> {
        return when (chatRequest) {
            is OpenChatRequest.ExistingChat -> chatEngine.getChatConfig(chatRequest.chatId)
            is OpenChatRequest.StartChatWithContact -> flowOfValue(ChatConfig.Default)
        }
    }

    suspend fun getFooterRendererForChat(chatId: ChatId): CustomChatFooterRenderer? =
        chatEngine.getFooterRendererForChat(chatId)

    suspend fun getMenuRendererForChat(chatId: ChatId): CustomChatMenuRenderer? =
        chatEngine.getMenuRendererForChat(chatId)

    suspend fun getCustomAppearanceForChat(chatId: ChatId): CustomChatAppearance? =
        chatEngine.getCustomAppearanceForChat(chatId)

    suspend fun animatesMessageReveal(chatId: ChatId): Boolean =
        chatEngine.animatesMessageReveal(chatId)

    suspend fun getLastRevealedTimestamp(chatId: ChatId): Timestamp? =
        chatEngine.getLastRevealedTimestamp(chatId)

    suspend fun setLastRevealedTimestamp(chatId: ChatId, timestamp: Timestamp) =
        chatEngine.setLastRevealedTimestamp(chatId, timestamp)

    suspend fun getCustomMessageRenderersForChat(chatId: ChatId): Map<String, CustomChatMessageRenderer<*>> =
        chatEngine.getCustomRenderersForChat(chatId)

    // A blocked chat signs nothing, and after unblocking it asks again before signing with the identity account.
    suspend fun blockUser(chatId: ChatId): Result<Unit> = runCatching {
        chatId.onContact { contactChat ->
            contactsRepository.withTransaction {
                contactsRepository.setBlocked(contactChat.contactAccountId, true)
                identitySigningConsent.revoke(contactChat.contactAccountId)
            }
            releaseChatSigner(contactChat.contactAccountId)
            pinnedChats.unpin(chatId)
            scheduledMessages.cancelAll(chatId)
        }
    }

    suspend fun unblockUser(chatId: ChatId): Result<Unit> = runCatching {
        chatId.onContact { contactChat ->
            contactsRepository.setBlocked(contactChat.contactAccountId, false)
        }
    }

    suspend fun leaveChat(chatId: ChatId): Result<Unit> {
        // LeftChat is signed by the chat signer, so the slot is released only after it was sent.
        return callController.endCall(chatId)
            .flatMap { notifyPeerLeftChat(chatId) }
            .flatMap {
                chatId.onContact { contactChat -> releaseChatSigner(contactChat.contactAccountId) }
                scheduledMessages.cancelAll(chatId)
                runCancellableCatching { deleteLocalChat(chatId) }
            }
    }

    fun subscribeIsIdentitySigningAllowed(chatId: ChatId): Flow<Boolean> {
        val contactChat = chatId.contactOrNull() ?: return flowOf { false }

        return identitySigningConsent.subscribe(contactChat.contactAccountId)
            .map { consent -> consent == IdentitySigningConsent.GRANTED }
    }

    suspend fun allowIdentitySigning(chatId: ChatId): Result<Unit> {
        val contactChat = chatId.contactOrNull() ?: return Result.success(Unit)

        return identitySigningConsent.allow(contactChat.contactAccountId)
    }

    fun subscribeSendingStuck(chatId: ChatId): Flow<Boolean> {
        val contactChat = chatId.contactOrNull() ?: return flowOf { false }
        return realChatSigners.observeStuck().map { contactChat.contactAccountId in it }.distinctUntilChanged()
    }

    fun shouldExplainNoPush(chatId: ChatId): Boolean {
        if (chatId.contactOrNull() == null) return false
        return noPushHint.takeFirstTime(chatId)
    }

    suspend fun makeChatPrivateAgain(chatId: ChatId): Result<Unit> {
        val contactChat = chatId.contactOrNull() ?: return Result.success(Unit)

        return identitySigningConsent.makePrivateAgain(contactChat.contactAccountId)
    }

    suspend fun declineIdentitySigning(chatId: ChatId): Result<Unit> {
        val contactChat = chatId.contactOrNull() ?: return Result.success(Unit)

        return identitySigningConsent.decline(contactChat.contactAccountId)
    }

    private suspend fun releaseChatSigner(contactAccountId: AccountId) {
        chatSigners.release(contactAccountId).logFailure("Failed to release chat signer slot")
    }

    fun subscribeRevisions(chatId: ChatId): Flow<Map<ChatMessageId, MessageRevision>> {
        return chatEngine.subscribeRevisions(chatId)
    }

    suspend fun sendEdit(chatId: ChatId, messageId: ChatMessageId, newText: String): Result<Unit> =
        runCancellableCatching { chatEngine.editMessage(chatId, messageId, newText) }
            .flatMap { if (isGroup(chatId)) groupService.sendEdit(chatId, messageId, newText) else Result.success(Unit) }
            .logFailure("Edit not sent")

    suspend fun deleteForMe(chatId: ChatId, messageId: ChatMessageId): Result<Unit> = withContext(coroutineDispatchers.io) {
        if (isGroup(chatId)) groupService.deleteForMe(chatId, messageId) else messageDeletion.deleteForMe(chatId, messageId)
    }

    suspend fun deleteForEveryone(chatId: ChatId, messageId: ChatMessageId): Result<Unit> = withContext(coroutineDispatchers.io) {
        if (isGroup(chatId)) groupService.deleteForEveryone(chatId, messageId) else messageDeletion.deleteForEveryone(chatId, messageId)
    }

    fun isGroup(chatId: ChatId): Boolean = SayLoGroupsExtension.groupIdOf(chatId) != null

    fun observeMessageMarks(): Flow<Map<ChatMessageId, MessageMark>> = messageLifecycle.observeMarks()

    suspend fun getEditHistory(chatId: ChatId, messageId: ChatMessageId): List<MessageEditHistoryItem> {
        return chatEngine.getEditHistory(chatId, messageId)
    }

    @OptIn(ExperimentalTime::class)
    suspend fun reclaimPayment(chatId: ChatId, messageId: ChatMessageId): Result<Unit> {
        return withContext(coroutineDispatchers.io) {
            val message = chatEngine.getMessageById(chatId, messageId)
            val payment = message?.paymentContentOrNull()
            if (message == null || payment == null) {
                return@withContext Result.failure(IllegalStateException("No payment message $messageId to reclaim"))
            }

            reclaimHandedOffCoinsUseCase.reclaim(
                coins = payment.accountIdsByCoinKey().values.toList(),
                groupId = reclaimGroupOf(messageId),
                handedOffAt = message.timestampInstant,
            ).onSuccess { awaitReclaimStarted(chatId, messageId) }
        }
    }

    private suspend fun awaitReclaimStarted(chatId: ChatId, messageId: ChatMessageId) {
        chatEngine.subscribeMessageById(chatId, messageId).first { message ->
            val status = message?.paymentContentOrNull()?.status
            status is CoinagePayment.Status.Reclaiming || status is CoinagePayment.Status.Reclaimed
        }
    }

    suspend fun acceptIncomingRequest(contactAccountId: AccountId): Result<Unit> {
        return withContext(coroutineDispatchers.io) {
            contactsRepository.getContactResult(contactAccountId)
                .mapError { ChatRequestError.ContactNotFound }
                .flatMap { incomingChatRequestProcessor.acceptIncomingRequest(it) }
        }
    }

    suspend fun declineIncomingRequest(contactAccountId: AccountId): Result<Unit> {
        return withContext(coroutineDispatchers.io) {
            contactsRepository.getContactResult(contactAccountId)
                .mapError { ChatRequestError.ContactNotFound }
                .flatMap { incomingChatRequestProcessor.declineIncomingRequest(it) }
        }
    }

    suspend fun cancelOutgoingRequest(contactAccountId: AccountId): Result<Unit> {
        return withContext(coroutineDispatchers.io) {
            outgoingChatRequestCanceller.cancel(contactAccountId)
        }
    }

    private suspend fun notifyPeerLeftChat(chatId: ChatId): Result<Unit> {
        val contact = chatId.contactOrNull()?.let { contactsRepository.getContact(it.contactAccountId) }

        if (contact == null || contact.isPeerLeft || chatSessionManager.getSession(contact.accountId) == null) {
            return Result.success(Unit)
        }

        return runCancellableCatching {
            val message = chatEngine.sendUserMessage(
                chatId = chatId,
                content = ChatMessage.Content.LeftChat
            )

            withTimeoutOrNull(LEFT_CHAT_SENT_TIMEOUT) {
                chatMessageRepository.subscribeMessageStatus(message.id)
                    .first { it == ChatMessage.Status.IS_SENT || it == ChatMessage.Status.IS_DELIVERED }
            }
        }
            .flatMap { sentStatus -> if (sentStatus != null) Result.success(Unit) else Result.failure(LeftChatNotSentError()) }
            .logFailure("Failed to notify peer about leaving chat")
    }

    private fun getChatDisplay(startNewContact: OpenChatRequest.StartChatWithContact): ChatDisplay {
        return chatDisplayGenerator.generateAccountChatDisplay(
            accountId = startNewContact.contactAccountId,
            username = startNewContact.username?.getDisplayUsername(),
            avatarUrl = startNewContact.avatar
        )
    }

    companion object {
        private val LEFT_CHAT_SENT_TIMEOUT = 15.seconds
    }
}
