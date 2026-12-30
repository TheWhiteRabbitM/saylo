package io.paritytech.polkadotapp.feature_chats_impl.data.notifications

import io.paritytech.polkadotapp.common.domain.model.AccountId
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.SayLoGroupsExtension
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.withoutAuthorLine
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.authorLine
import io.paritytech.polkadotapp.feature_chats_impl.domain.calls.missedCalls
import io.paritytech.polkadotapp.feature_chats_impl.domain.profile.SayLoPhotoLink
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageOrigin
import io.paritytech.polkadotapp.feature_chats_api.domain.model.Contact
import io.paritytech.polkadotapp.feature_chats_api.domain.model.privacyKey
import io.paritytech.polkadotapp.common.domain.privacy.SayLoPrivacy
import io.paritytech.polkadotapp.feature_chats_impl.domain.profile.SayLoMessageMeta
import io.paritytech.polkadotapp.feature_chats_impl.domain.profile.SayLoNicknameStore
import io.paritytech.polkadotapp.feature_chats_api.domain.model.isSayLoGroupEnvelope
import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import io.novasama.substrate_sdk_android.extensions.fromHex
import io.paritytech.polkadotapp.chains.multiNetwork.ChainRegistry
import io.paritytech.polkadotapp.chains.multiNetwork.KnownChains
import io.paritytech.polkadotapp.chains.network.binding.Balance
import io.paritytech.polkadotapp.common.data.app.AppLifecycleState
import io.paritytech.polkadotapp.common.domain.model.toDataByteArray
import io.paritytech.polkadotapp.common.presentation.AppLifecycleObserver
import io.paritytech.polkadotapp.common.utils.logFailure
import io.paritytech.polkadotapp.feature_account_api.data.repository.AccountRepository
import io.paritytech.polkadotapp.feature_calls_api.domain.CallController
import io.paritytech.polkadotapp.feature_chats_api.domain.ChatActiveTracker
import io.paritytech.polkadotapp.feature_chats_api.domain.middleware.bot.asAnyRenderer
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatId
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessage
import io.paritytech.polkadotapp.feature_chats_api.domain.notifications.ChatPushContent
import io.paritytech.polkadotapp.feature_chats_api.domain.notifications.IncomingChatPushDecoder
import io.paritytech.polkadotapp.feature_chats_api.domain.notifications.IncomingChatPushDecoder.Companion.MESSAGE_KEY
import io.paritytech.polkadotapp.feature_chats_api.domain.notifications.IncomingChatPushDecoder.Companion.PUSH_ID_KEY
import io.paritytech.polkadotapp.feature_chats_api.domain.notifications.StrippedChatPushContent
import io.paritytech.polkadotapp.feature_chats_api.domain.username.FallbackUsernameGenerator
import io.paritytech.polkadotapp.feature_chats_impl.data.hop.compaction.CompactionExpansionStarter
import io.paritytech.polkadotapp.feature_chats_impl.data.model.isTransient
import io.paritytech.polkadotapp.feature_chats_impl.data.model.toChatMessageOrUnsupported
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ChatMessageRepository
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ContactsRepository
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ProcessedChatMessageRepository
import io.paritytech.polkadotapp.feature_chats_impl.domain.ChatEngine
import io.paritytech.polkadotapp.feature_chats_impl.domain.ChatMessageSaveConflictStrategy
import io.paritytech.polkadotapp.feature_chats_impl.domain.getCustomMessageRenderer
import io.paritytech.polkadotapp.feature_chats_impl.utils.ChatMessageMappingHelper
import io.paritytech.polkadotapp.feature_chats_impl.utils.emojiRes
import io.paritytech.polkadotapp.feature_chats_impl.utils.nameRes
import io.paritytech.polkadotapp.feature_chats_impl.utils.toAttachmentType
import io.paritytech.polkadotapp.feature_device_sync_api.domain.activeInstallation.ActiveInstallationState
import io.paritytech.polkadotapp.feature_device_sync_api.domain.activeInstallation.ActiveInstallationStateProvider
import io.paritytech.polkadotapp.feature_statement_store_api.data.StatementRequestDecoder
import io.paritytech.polkadotapp.feature_tokens_api.presentation.formatter.TokenAmountFormatter
import io.paritytech.polkadotapp.feature_tokens_api.presentation.model.RoundPrecision
import io.paritytech.polkadotapp.tools_push_notifications_api.PushNotificationHandler
import kotlinx.coroutines.flow.first
import timber.log.Timber
import javax.inject.Inject
import io.paritytech.polkadotapp.common.R as RCommon

// v2 fields
private const val SENDER_PUBKEY = "sender_pubkey"
private const val STATEMENT_TOPIC = "statement_topic"
private const val STATEMENT_DATA = "statement_data"

internal class ChatPushNotificationHandler @Inject constructor(
    private val incomingChatPushDecoder: IncomingChatPushDecoder,
    private val chatMessageRepository: ChatMessageRepository,
    private val chatNotificationPublisher: ChatNotificationPublisher,
    private val tokenAmountFormatter: TokenAmountFormatter,
    private val messageMappingHelper: ChatMessageMappingHelper,
    private val statementRequestDecoder: StatementRequestDecoder,
    private val chatActiveTracker: ChatActiveTracker,
    private val appLifecycleObserver: AppLifecycleObserver,
    private val chatEngine: ChatEngine,
    private val fallbackUsernameGenerator: FallbackUsernameGenerator,
    private val callController: CallController,
    private val processedChatMessageRepository: ProcessedChatMessageRepository,
    private val contactsRepository: ContactsRepository,
    private val accountRepository: AccountRepository,
    private val chainRegistry: ChainRegistry,
    private val knownChains: KnownChains,
    private val compactionExpansionStarter: CompactionExpansionStarter,
    private val activeInstallationStateProvider: ActiveInstallationStateProvider,
    private val nicknameStore: SayLoNicknameStore,
    private val privacy: SayLoPrivacy,
    @param:ApplicationContext private val appContext: Context
) : PushNotificationHandler {
    override suspend fun canHandle(data: Map<String, String>): Boolean {
        return data.isLegacyChatPush() || data.isNewSpecChatPush()
    }

    override suspend fun handle(data: Map<String, String>) {
        if (activeInstallationStateProvider.observeState().first() == ActiveInstallationState.NOT_THIS_INSTALLATION) return

        if (data.isNewSpecChatPush()) {
            handleNewSpec(data)
        } else {
            handleLegacy(data)
        }
    }

    private suspend fun handleLegacy(data: Map<String, String>) {
        val decoded = incomingChatPushDecoder.decode(data)
            .onFailure { Timber.e(it, "Failed to decode chat push") }
            .getOrNull() ?: return

        val pushContent = decoded.content
        if (pushContent is ChatPushContent.Full) {
            chatEngine.saveMessage(pushContent.message, ChatMessageSaveConflictStrategy.IGNORE)
        }

        val callerName = decoded.contact.username
            ?: fallbackUsernameGenerator.generateFromAccountId(decoded.contact.accountId)

        val offer = pushContent.dataChannelOfferOrNull()
        if (offer != null) {
            handleIncomingCallOffer(decoded.chatId, pushContent.messageId, offer, callerName)
        } else {
            publishIncomingMessageNotification(decoded.chatId, callerName) { pushContent.toMessageText(decoded.chatId) }
        }
    }

    private suspend fun handleIncomingCallOffer(
        chatId: ChatId,
        offerId: String,
        offer: ChatMessage.Content.DataChannelOffer,
        callerName: String,
    ) {
        if (!processedChatMessageRepository.tryMarkProcessed(offerId)) return

        callController.initiateIncomingCall(
            chatId = chatId,
            offerId = offerId,
            callerName = callerName,
            withVideo = offer.purpose == ChatMessage.Content.DataChannelOffer.Purpose.VIDEO_CALL,
        )
    }

    private suspend fun handleNewSpec(data: Map<String, String>) {
        val senderAccountId = data.getValue(SENDER_PUBKEY).fromHex().toDataByteArray()

        val contact = contactsRepository.getContact(senderAccountId) ?: return
        if (contact.isBlocked) return

        val encryptedStatementData = data[STATEMENT_DATA]?.fromHex() ?: return // TODO: handle statement fetch

        val ownMetaAccount = accountRepository.getAccountById(contact.ourMetaAccountId) ?: return
        val ourStatementAccountId = ownMetaAccount.accountIdIn(chainRegistry.getChain(knownChains.people))

        val encodedMessages = statementRequestDecoder
            .decodeMessages(
                sharedSecretDerivationDomain = contact.sharedSecretDerivationDomain,
                peerEncryptionPublicKey = contact.chatKey,
                ourStatementAccountId = ourStatementAccountId,
                encryptedRequest = encryptedStatementData,
            )
            .logFailure("Failed to decode incoming push statement data")
            .getOrNull()
            .orEmpty()

        if (encodedMessages.isEmpty()) return

        val chatMessages = encodedMessages.filterNot { it.isTransient() }.mapNotNull { encoded ->
            encoded.toChatMessageOrUnsupported(
                authorAccountId = contact.accountId,
                contactAccountId = contact.accountId,
                messageStatus = ChatMessage.Status.NEW
            ).getOrNull()
        }

        if (chatMessages.isEmpty()) return

        val existingStatuses = chatMessageRepository.getMessageStatuses(chatMessages.map { it.id })
        val previouslyUnseen = chatMessages.filterNot { it.id in existingStatuses }

        for (chatMessage in chatMessages.sortedBy { it.timestamp }) {
            chatEngine.saveMessage(chatMessage, ChatMessageSaveConflictStrategy.IGNORE)
        }

        if (chatMessages.any { it.content is ChatMessage.Content.CompactionCommit }) {
            compactionExpansionStarter.startExpansion()
        }

        if (previouslyUnseen.isEmpty()) return

        val contactChatId = ChatId.fromContact(contact.accountId)
        chatMessages.forEach { message ->
            (message.content as? ChatMessage.Content.Text)?.text
                ?.let(SayLoMessageMeta::extract)
                ?.get(SayLoMessageMeta.NICKNAME)
                ?.let { nicknameStore.onNicknameReceived(contact.accountId, it) }
        }
        val displayName = nicknameStore.nicknameOf(contact.accountId)
            ?: contact.username
            ?: fallbackUsernameGenerator.generateFromAccountId(contact.accountId)

        for (chatMessage in previouslyUnseen.sortedBy { it.timestamp }) {
            val text = (chatMessage.content as? ChatMessage.Content.Text)?.text
            if (text != null && isSayLoGroupEnvelope(text)) continue
            publishIncomingMessageNotification(contactChatId, displayName) { chatMessage.content.toMessageText(contactChatId) }
        }
    }

    // SayLo: push never reaches this build, so messages pulled by a session (foreground or background poll) notify here.
    suspend fun notifyReceivedInSession(contact: Contact, messages: List<ChatMessage>) {
        val now = System.currentTimeMillis()
        val missedCalls = messages.missedCalls(now)
        val fresh = messages.filter { message ->
            message.origin is ChatMessageOrigin.Contact &&
                message.content.isDisplayableAsPush() &&
                (message.content !is ChatMessage.Content.DataChannelOffer || message in missedCalls) &&
                now - message.timestamp < SESSION_NOTIFICATION_MAX_AGE_MS
        }
        if (fresh.isEmpty()) return

        val contactChatId = ChatId.fromContact(contact.accountId)
        val displayName = nicknameStore.nicknameOf(contact.accountId)
            ?: contact.username
            ?: fallbackUsernameGenerator.generateFromAccountId(contact.accountId)

        for (chatMessage in fresh.sortedBy { it.timestamp }) {
            val text = (chatMessage.content as? ChatMessage.Content.Text)?.text
            if (text != null && isSayLoGroupEnvelope(text)) continue
            publishIncomingMessageNotification(contactChatId, displayName) {
                if (chatMessage in missedCalls) chatMessage.missedCallText() else chatMessage.content.toMessageText(contactChatId)
            }
        }
    }

    suspend fun notifyChatRequest(contact: Contact, sentAt: Long) {
        if (System.currentTimeMillis() - sentAt >= SESSION_NOTIFICATION_MAX_AGE_MS) return

        val displayName = contact.username ?: fallbackUsernameGenerator.generateFromAccountId(contact.accountId)
        publishIncomingMessageNotification(ChatId.fromContact(contact.accountId), displayName) {
            appContext.getString(RCommon.string.chat_notification_request_received)
        }
    }

    private fun ChatMessage.missedCallText(): String {
        val isVideo = (content as? ChatMessage.Content.DataChannelOffer)?.purpose == ChatMessage.Content.DataChannelOffer.Purpose.VIDEO_CALL
        return appContext.getString(if (isVideo) RCommon.string.chat_message_call_missed_video else RCommon.string.chat_message_call_missed_voice)
    }

    /** Group messages notify once they are in their room: only then is it known that they are new and allowed. */
    suspend fun notifyGroupMessage(chatId: ChatId, groupName: String, message: ChatMessage, sentAt: Long) {
        if (System.currentTimeMillis() - sentAt >= SESSION_NOTIFICATION_MAX_AGE_MS) return

        publishIncomingMessageNotification(chatId, groupName) {
            message.content.withoutAuthorLine().toMessageText(chatId)?.let { "${message.content.authorLine()}: $it" }
        }
    }

    fun notifyJoinRequest(groupId: String, member: String, memberName: String, groupName: String) {
        val groupChatId = SayLoGroupsExtension.chatIdFor(groupId)
        val masked = privacy.shouldMaskNotification(groupChatId.privacyKey())

        chatNotificationPublisher.publishJoinRequest(
            groupChatId = groupChatId,
            member = member,
            title = if (masked) appContext.getString(RCommon.string.app_brand_name) else groupName,
            text = if (masked) {
                appContext.getString(RCommon.string.privacy_notification_masked)
            } else {
                appContext.getString(RCommon.string.group_join_request_text, memberName, groupName)
            },
        )
    }

    fun notifyGroupInvite(groupId: String, inviter: AccountId, inviterName: String, groupName: String) {
        val inviterChatId = ChatId.fromContact(inviter)
        val masked = privacy.shouldMaskNotification(inviterChatId.privacyKey())

        chatNotificationPublisher.publishGroupInvite(
            inviterChatId = inviterChatId,
            groupId = groupId,
            title = appContext.getString(RCommon.string.app_brand_name),
            text = if (masked) {
                appContext.getString(RCommon.string.privacy_notification_masked)
            } else {
                appContext.getString(RCommon.string.group_invite_received_text, inviterName, groupName)
            },
        )
    }

    private suspend fun publishIncomingMessageNotification(
        contactChatId: ChatId,
        displayName: String,
        formatMessageText: suspend () -> String?,
    ) {
        val appState = appLifecycleObserver.getCurrentState()
        val activeChatId = chatActiveTracker.getActive()

        if (activeChatId == contactChatId && appState == AppLifecycleState.FOREGROUND) return

        val rawText = formatMessageText() ?: return
        val masked = privacy.shouldMaskNotification(contactChatId.privacyKey())
        val viewOnce = SayLoMessageMeta.extract(rawText)?.containsKey(SayLoMessageMeta.VIEW_ONCE) == true

        chatNotificationPublisher
            .publishNewMessageReceived(
                chatId = contactChatId,
                username = if (masked) appContext.getString(RCommon.string.app_brand_name) else displayName,
                text = when {
                    masked -> appContext.getString(RCommon.string.privacy_notification_masked)
                    viewOnce -> appContext.getString(RCommon.string.view_once_notification)
                    else -> SayLoPhotoLink.strip(SayLoMessageMeta.strip(rawText))
                }
            )
    }

    private fun ChatPushContent.dataChannelOfferOrNull(): ChatMessage.Content.DataChannelOffer? {
        val content = when (this) {
            is ChatPushContent.Full -> message.content
            is ChatPushContent.Stripped -> (content as? StrippedChatPushContent.Regular)?.content
        }

        return content as? ChatMessage.Content.DataChannelOffer
    }

    private suspend fun ChatPushContent.toMessageText(chatId: ChatId): String? {
        return when (this) {
            is ChatPushContent.Full -> message.content.toMessageText(chatId)

            is ChatPushContent.Stripped -> when (val content = content) {
                is StrippedChatPushContent.Regular -> content.content.toMessageText(chatId)
                is StrippedChatPushContent.CoinagePayment -> paymentText(content.totalValue)
            }
        }
    }

    private suspend fun paymentText(totalValue: Balance): String {
        val tokenAmount = messageMappingHelper.extractTokenAmount(totalValue)

        val value = tokenAmountFormatter.formatTokenAmount(
            tokenAmount = tokenAmount,
            precision = RoundPrecision.DEFAULT
        )

        return appContext.getString(
            RCommon.string.chat_notification_payment,
            value
        )
    }

    private suspend fun ChatMessage.Content.toMessageText(chatId: ChatId): String? {
        return when (val content = this) {
            is ChatMessage.Content.Text -> content.text

            is ChatMessage.Content.CoinagePayment -> paymentText(content.totalValue)

            is ChatMessage.Content.ContactAdded -> {
                appContext.getString(RCommon.string.chat_notification_contact_added)
            }

            is ChatMessage.Content.LeftChat -> null

            is ChatMessage.Content.Token -> null

            is ChatMessage.Content.RichText -> {
                if (content.attachments.isNotEmpty()) {
                    val attachmentType = content.attachments.first().meta.toAttachmentType()
                    val emoji = appContext.getString(attachmentType.emojiRes())
                    val hasCaption = !content.text?.let(SayLoMessageMeta::strip)?.let(SayLoPhotoLink::strip).isNullOrBlank()
                    val meta = content.text?.let(SayLoMessageMeta::extract).orEmpty()
                    if (hasCaption) {
                        "$emoji ${content.text}"
                    } else {
                        SayLoMessageMeta.append("$emoji ${appContext.getString(attachmentType.nameRes())}", meta)
                    }
                } else {
                    content.text
                }
            }

            is ChatMessage.Content.Reacted -> {
                appContext.getString(RCommon.string.chat_notification_reaction_added, content.content.emoji)
            }

            is ChatMessage.Content.ReactionRemoved -> null

            is ChatMessage.Content.Unsupported -> unsupportedText()

            is ChatMessage.Content.Custom<*> -> {
                val renderer = chatEngine.getCustomMessageRenderer(chatId, content.rendererId)
                    ?: return unsupportedText()

                @Suppress("UNCHECKED_CAST")
                renderer.asAnyRenderer()
                    .formatNotificationContent(content as ChatMessage.Content.Custom<Any?>)
                    .logFailure("Failed to format custom message content")
                    .getOrElse { unsupportedText() }
            }

            is ChatMessage.Content.DataChannelOffer -> {
                appContext.getString(RCommon.string.chat_last_message_call_started)
            }

            is ChatMessage.Content.Edited,
            is ChatMessage.Content.DataChannelAnswer,
            is ChatMessage.Content.DataChannelIceCandidate,
            is ChatMessage.Content.DataChannelClosed,
            is ChatMessage.Content.DeviceAdded,
            is ChatMessage.Content.DeviceRemoved,
            is ChatMessage.Content.CompactionCommit,
            is ChatMessage.Content.CompactionUnavailable -> null

            is ChatMessage.Content.ChatAccepted,
            is ChatMessage.Content.DeviceChatAccepted -> {
                appContext.getString(RCommon.string.chat_notification_request_approved)
            }

            is ChatMessage.Content.ChatRequest -> content.welcome?.text
        }
    }

    private fun unsupportedText() = appContext.getString(RCommon.string.chat_message_unsupported)

    private fun Map<String, String>.isLegacyChatPush(): Boolean {
        return this[PUSH_ID_KEY] != null && this[MESSAGE_KEY] != null
    }

    private fun Map<String, String>.isNewSpecChatPush(): Boolean {
        return this[SENDER_PUBKEY] != null && this[STATEMENT_TOPIC] != null
    }
}

// A phone left off for days still tells what arrived; anything older is history restored or replayed from the network.
private const val SESSION_NOTIFICATION_MAX_AGE_MS = 7L * 24 * 60 * 60 * 1000

internal fun ChatMessage.Content.isDisplayableAsPush(): Boolean = when (this) {
    is ChatMessage.Content.Text,
    is ChatMessage.Content.RichText,
    is ChatMessage.Content.Reacted,
    is ChatMessage.Content.ContactAdded,
    is ChatMessage.Content.ChatAccepted,
    is ChatMessage.Content.DeviceChatAccepted,
    is ChatMessage.Content.CoinagePayment,
    is ChatMessage.Content.DataChannelOffer,
    is ChatMessage.Content.ChatRequest,
    is ChatMessage.Content.Unsupported,
    is ChatMessage.Content.Custom<*> -> true

    is ChatMessage.Content.LeftChat,
    is ChatMessage.Content.Token,
    is ChatMessage.Content.ReactionRemoved,
    is ChatMessage.Content.Edited,
    is ChatMessage.Content.DataChannelAnswer,
    is ChatMessage.Content.DataChannelIceCandidate,
    is ChatMessage.Content.DataChannelClosed,
    is ChatMessage.Content.DeviceAdded,
    is ChatMessage.Content.DeviceRemoved,
    is ChatMessage.Content.CompactionCommit,
    is ChatMessage.Content.CompactionUnavailable -> false
}
