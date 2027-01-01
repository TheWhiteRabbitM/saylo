package io.paritytech.polkadotapp.feature_chats_impl.presentation.feed

import io.paritytech.polkadotapp.feature_chats_impl.domain.telegram.isTelegramChat
import io.paritytech.polkadotapp.feature_chats_impl.presentation.shareToChat.ShareToChatPayload
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.models.ScheduledMessageUiModel
import io.paritytech.polkadotapp.feature_chats_api.presentation.model.MessagePopUpUiState
import io.paritytech.polkadotapp.feature_chats_api.presentation.model.AllowedMessageMenuAction
import kotlinx.coroutines.flow.onStart
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.hex
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.SayLoGroupsExtension
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toImmutableMap
import io.paritytech.polkadotapp.common.presentation.keyboard.KeyboardImage
import io.paritytech.polkadotapp.feature_chats_impl.domain.models.canSendMessage
import io.paritytech.polkadotapp.feature_chats_api.presentation.model.isOutgoing
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatId
import io.paritytech.polkadotapp.common.R as RCommon
import io.paritytech.polkadotapp.common.data.storage.file.FileProvider
import io.paritytech.polkadotapp.common.utils.InformationSize.Companion.bytes
import io.paritytech.polkadotapp.feature_chats_impl.data.voice.VOICE_MIME_TYPE
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.voice.DictationController
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.voice.VoiceRecordingController
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.voice.VoiceTranscript
import kotlinx.coroutines.flow.firstOrNull
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatVariant
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.models.ChatMenuAction
import android.Manifest
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import dagger.hilt.android.lifecycle.HiltViewModel
import io.paritytech.polkadotapp.common.domain.model.Timestamp
import io.paritytech.polkadotapp.common.presentation.clipboard.ClipboardService
import io.paritytech.polkadotapp.common.presentation.loading.LoadingState
import io.paritytech.polkadotapp.common.presentation.loading.awaitLoaded
import io.paritytech.polkadotapp.common.presentation.loading.dataOrNull
import io.paritytech.polkadotapp.common.presentation.loading.onLoaded
import io.paritytech.polkadotapp.common.presentation.screens.BaseViewModel
import io.paritytech.polkadotapp.common.presentation.ui.errors.UnexpectedPresentationError
import io.paritytech.polkadotapp.common.utils.CoroutineDispatchers
import io.paritytech.polkadotapp.common.utils.OneShotEventChannel
import io.paritytech.polkadotapp.common.utils.collectionIndexOrNull
import io.paritytech.polkadotapp.common.utils.combineToPair
import io.paritytech.polkadotapp.common.utils.combineToTriple
import io.paritytech.polkadotapp.common.utils.flowOf
import io.paritytech.polkadotapp.common.utils.launchUnit
import io.paritytech.polkadotapp.common.utils.logFailure
import io.paritytech.polkadotapp.common.utils.mapResult
import io.paritytech.polkadotapp.common.utils.permissions.PermissionAsker
import io.paritytech.polkadotapp.common.utils.permissions.PermissionResult
import io.paritytech.polkadotapp.common.utils.shareInBackground
import io.paritytech.polkadotapp.common.utils.stateInBackground
import io.paritytech.polkadotapp.common.utils.throttleLatest
import io.paritytech.polkadotapp.common.utils.withLoading
import io.paritytech.polkadotapp.feature_account_api.presentation.address.model.ExtractedAddress
import io.paritytech.polkadotapp.feature_account_api.presentation.address.model.ExtractedAddressParcel
import io.paritytech.polkadotapp.feature_calls_api.domain.CallStateTracker
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatConfig
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessage
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageId
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageReactionContent
import io.paritytech.polkadotapp.feature_chats_api.domain.model.OpenChatRequest
import io.paritytech.polkadotapp.feature_chats_api.domain.model.computeChatId
import io.paritytech.polkadotapp.feature_chats_api.domain.model.contactOrNull
import io.paritytech.polkadotapp.feature_chats_api.domain.model.isUser
import io.paritytech.polkadotapp.feature_chats_api.presentation.model.ChatFeedPayload
import io.paritytech.polkadotapp.feature_chats_api.presentation.model.ChatMessageUiModel
import io.paritytech.polkadotapp.feature_chats_api.presentation.model.FirstNewMessageInfo
import io.paritytech.polkadotapp.feature_chats_api.presentation.model.HighlightedMessage
import io.paritytech.polkadotapp.feature_chats_api.presentation.model.MessageAction
import io.paritytech.polkadotapp.feature_chats_api.presentation.model.MessageRevisionUiModel
import io.paritytech.polkadotapp.feature_chats_api.presentation.model.isUnread
import io.paritytech.polkadotapp.feature_chats_api.presentation.model.toOpenChatRequest
import io.paritytech.polkadotapp.feature_chats_impl.ChatsRouter
import io.paritytech.polkadotapp.feature_chats_impl.domain.error.asAttachmentError
import io.paritytech.polkadotapp.feature_chats_impl.domain.error.asChatRequestError
import io.paritytech.polkadotapp.feature_chats_impl.domain.interactors.ChatFeedInteractor
import io.paritytech.polkadotapp.feature_chats_impl.domain.models.ChatUserInputState
import io.paritytech.polkadotapp.feature_chats_impl.domain.models.InitiateCallResult
import io.paritytech.polkadotapp.feature_chats_impl.domain.models.isPeerLeft
import io.paritytech.polkadotapp.feature_chats_impl.presentation.error.BusyInAnotherChatPresentationError
import io.paritytech.polkadotapp.feature_chats_impl.presentation.error.PeerLeftChatPresentationError
import io.paritytech.polkadotapp.feature_chats_impl.presentation.error.toPresentationError
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.draft.ChatDraftController
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.mappers.ChatMessageUiMapper
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.mappers.toChatInputUiState
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.models.ChatInputUiState
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.models.ChatMenuState
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.models.ChatMenuType
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.models.ChatMessagesState
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.models.ChatRequestAnswerProgress
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.models.ChatSendMessageInputState
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.models.InputMessageRelation
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.models.MessagePopUpSelection
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.models.isNotNone
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.models.sendableMessageState
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.models.sendableMessageText
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.models.toUi
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.utils.AttachmentExecutor
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.utils.AttachmentResult
import io.paritytech.polkadotapp.feature_coinage_api.domain.usecase.asReclaimHandedOffCoinsError
import io.paritytech.polkadotapp.feature_wallet_api.presentation.enterAmount.SendEnterAmountPayload
import io.paritytech.polkadotapp.feature_wallet_api.presentation.enterAmount.TransferMethodPayload
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject
import kotlin.math.max
import kotlin.time.Duration.Companion.milliseconds

private const val MAX_CHAT_MESSAGE_LENGTH = 500
private const val NEWEST_MESSAGE_POSITION = 0

private const val IMAGE_MIME_PREFIX = "image/"

@HiltViewModel
class ChatFeedViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val router: ChatsRouter,
    private val interactor: ChatFeedInteractor,
    private val messageUiMapper: ChatMessageUiMapper,
    private val clipboardService: ClipboardService,
    private val menuActionsProvider: ChatMenuActionsProvider,
    private val permissionAsker: PermissionAsker,
    private val attachmentExecutor: AttachmentExecutor,
    private val dispatchers: CoroutineDispatchers,
    private val voiceRecordingController: VoiceRecordingController,
    private val dictationController: DictationController,
    private val fileProvider: FileProvider,
    draftControllerFactory: ChatDraftController.Factory,
    callStateTracker: CallStateTracker
) : BaseViewModel(), ChatFeedContract {
    private val payload: ChatFeedPayload = savedStateHandle.getPayload()

    private val openChatRequest: OpenChatRequest = payload.toOpenChatRequest()
    private val chatId = openChatRequest.computeChatId()

    override val isTelegramChat = chatId.isTelegramChat()

    private val messagePopupSection = MutableStateFlow<MessagePopUpSelection?>(null)
    private val _highlightEvents = OneShotEventChannel<HighlightedMessage>()
    override val highlightEvents = _highlightEvents.receiveAsFlow()
    override val scrollToPosition = MutableSharedFlow<Int>()
    private val lastReadMessageTimestamp = MutableStateFlow<Timestamp>(0)

    private val originDisplayResolver = interactor.observeMessageOriginDisplayResolver(openChatRequest)
        .shareInBackground()

    private val reactions = interactor.subscribeChatReactions(chatId).shareInBackground()

    private val revisions = interactor.subscribeRevisions(chatId).shareInBackground()

    private val customMessageRenderers = flowOf { interactor.getCustomMessageRenderersForChat(chatId) }

    private val animatesMessageReveal = flowOf { interactor.animatesMessageReveal(chatId) }
        .shareInBackground()

    private val revealedUpTo = MutableStateFlow<Timestamp?>(null)

    private val chatInputStateType = interactor.subscribeUserInputState(openChatRequest)
        .distinctUntilChanged()
        .shareInBackground()

    private val keepsLastContent = chatInputStateType
        .map { it is ChatUserInputState.AcceptChatRequest || it is ChatUserInputState.ChatRequestCancelled }
        .distinctUntilChanged()

    private val gatedDomainMessages = combine(
        interactor.subscribeMessages(chatId).withLastContentKept(keepsLastContent) { it.isNotEmpty() },
        animatesMessageReveal,
        revealedUpTo,
    ) { domainMessages, animates, revealed ->
        gateMessageReveal(domainMessages, animates, revealed)
    }.stateInBackground(initialValue = GatedMessages(visibleMessages = emptyList(), revealingMessageId = null, revealComplete = false))

    override val revealingMessageId = gatedDomainMessages
        .map { it.revealingMessageId }
        .distinctUntilChanged()
        .stateInBackground(initialValue = null)

    private val revealComplete = gatedDomainMessages
        .map { it.revealComplete }
        .distinctUntilChanged()
        .stateInBackground(initialValue = false)

    private val reclaimRequestedMessageIds = MutableStateFlow<Set<ChatMessageId>>(emptySet())

    private val messages = combine(
        combineToTriple(
            gatedDomainMessages.map { it.visibleMessages },
            callStateTracker.observeActiveCall().map { state -> state?.takeIf { it.chatId == chatId } },
            chatInputStateType
        ),
        combineToPair(reactions, interactor.subscribePeerSeenOrder(chatId)),
        originDisplayResolver,
        combineToTriple(revisions, reclaimRequestedMessageIds, interactor.observeMessageMarks()),
        customMessageRenderers
    ) { (messages, activeCall, userInputState), (reactions, peerSeenOrder), originDisplayResolver, (revisionsMap, reclaimRequestedIds, _), customMessageRenderers ->
        messageUiMapper.map(
            messages,
            originDisplayResolver,
            reactions,
            revisionsMap,
            peerSeenOrder,
            reclaimRequestedIds,
            customMessageRenderers,
            activeCall,
            userInputState
        )
    }.shareInBackground()

    override val chatDisplay = interactor.observeChatDisplay(openChatRequest)
        .withLastContentKept(keepsLastContent) { it.isSuccess }
        .mapResult { it.toUi() }
        .withLoading()
        .stateInBackground(initialValue = LoadingState.Loading)

    override val headerRenderer = flowOf {
        interactor.getHeaderRendererForChat(chatId)
    }.stateInBackground(initialValue = null)

    override val config = interactor.getChatConfig(openChatRequest)
        .stateInBackground(initialValue = ChatConfig.Default)

    override val menuRenderer = flowOf {
        interactor.getMenuRendererForChat(chatId)
    }.stateInBackground(initialValue = null)

    override val toolbarActions = combine(
        chatInputStateType,
        menuRenderer,
    ) { inputStateType, renderer ->
        val hasRenderer = renderer != null
        menuActionsProvider.getToolbarActions(openChatRequest, inputStateType, addMenuIconForcibly = hasRenderer)
    }.stateInBackground(initialValue = persistentListOf())

    override val showPrivacyWarning = interactor.subscribeIsIdentitySigningAllowed(chatId)
        .stateInBackground(initialValue = false)

    override val popupState = combine(
        messagePopupSection,
        reactions,
        originDisplayResolver,
        messages,
        chatInputStateType,
    ) { popupSelection, reactions, originDisplayResolver, messagesList, chatInputStateType ->
        if (popupSelection == null) return@combine null

        messageUiMapper.constructPopUpState(popupSelection, reactions, originDisplayResolver, messagesList, chatInputStateType)
    }.combine(interactor.observeMessageMarks().onStart { emit(emptyMap()) }) { popup, marks ->
        // What is meant to disappear must not live on in another chat.
        if (popup is MessagePopUpUiState.ActionMenu && popup.message.id in marks) popup.withoutForward() else popup
    }.combine(chatInputStateType) { popup, inputState ->
        if (isTelegramChat && popup is MessagePopUpUiState.ActionMenu) popup.forTelegram(inputState) else popup
    }.stateIn(this, SharingStarted.Eagerly, null)

    private val messageInputState = MutableStateFlow(ChatSendMessageInputState())
    private val chatRequestAnswerProgress = MutableStateFlow(ChatRequestAnswerProgress.None)

    private val draftController = draftControllerFactory.create(this, openChatRequest, messageInputState)

    override val voiceDictation = dictationController.state.stateIn(this, SharingStarted.Eagerly, null)

    override val chatInputUiState = combine(
        messageInputState,
        chatInputStateType,
        chatRequestAnswerProgress,
        combineToPair(
            interactor.observeGroupClosed(chatId).onStart { emit(null) },
            interactor.observeTelegramPause(chatId),
        ),
    ) { messageInput, chatInputStateType, answerProgress, (groupClosed, telegramPause) ->
        val state = chatInputStateType.toChatInputUiState(messageInput, answerProgress)
        when {
            state !is ChatInputUiState.Hidden -> state
            groupClosed != null -> ChatInputUiState.GroupClosed(groupClosed)
            telegramPause != null -> ChatInputUiState.TelegramPaused(telegramPause.reason, telegramPause.username)
            else -> state
        }
    }.stateIn(this, SharingStarted.Eagerly, ChatInputUiState.Hidden)

    private val firstNewMessageInfo = messages
        .take(1)
        .map { messagesList ->
            val index = messagesList.indexOfLast { it.isUnread() }.collectionIndexOrNull()

            if (index != null) {
                FirstNewMessageInfo(
                    index = index,
                    messageId = messagesList[index].id
                )
            } else null
        }
        .shareInBackground()

    private val unreadCounter = combine(
        messages,
        lastReadMessageTimestamp.throttleLatest(50.milliseconds),
    ) { messagesList, lastReadTimestamp ->
        messagesList.count { it.isUnread() && it.timestamp > lastReadTimestamp }
    }.shareInBackground()

    override val chatMessagesState = combine(
        messages,
        firstNewMessageInfo,
        unreadCounter.distinctUntilChanged(),
    ) { messagesList, firstNewMessageInfo, unreadCounter ->
        ChatMessagesState(
            messages = messagesList,
            unreadCounter = unreadCounter,
            firstNewMessageInfo = firstNewMessageInfo
        )
    }
        .withLoading()
        .stateIn(CoroutineScope(coroutineContext + dispatchers.computation), SharingStarted.Eagerly, LoadingState.Loading)

    override val messageAuthors = combine(messages, originDisplayResolver) { messages, resolver ->
        if (!interactor.isGroup(chatId)) return@combine persistentMapOf()

        messages.filter { it.direction == ChatMessageUiModel.Direction.INCOMING }.associate { it.id to resolver.displayOf(it.origin).name }.toImmutableMap()
    }.stateInBackground(initialValue = persistentMapOf())

    override val messageMarks = interactor.observeMessageMarks()
        .map { it.toImmutableMap() }
        .stateInBackground(initialValue = persistentMapOf())

    override val menuState = MutableStateFlow(ChatMenuState())

    override val footerRenderer = combine(
        flowOf { interactor.getFooterRendererForChat(chatId) },
        revealComplete,
    ) { renderer, revealed ->
        renderer.takeIf { revealed }
    }.stateInBackground(initialValue = null)

    override val customAppearance = flowOf {
        interactor.getCustomAppearanceForChat(chatId)
    }.stateInBackground(initialValue = null)

    init {
        launch {
            interactor.awaitChatForbidden(chatId)
            router.back()
        }

        launch {
            interactor.subscribeSendingStuck(chatId).firstOrNull { it } ?: return@launch
            menuState.update { it.copy(isVisible = true, type = ChatMenuType.SendingStuck) }
        }

        seedMessageRevealProgress()
        handleMarkMessagesAsReadTrigger()
        markNonDisplayableMessagesAsRead()
        draftController.start()
        putDictationInInput()
        jumpToTargetMessageIfNeeded()
        closeScreenWhenChatRemoved()
    }

    override fun onCleared() {
        interactor.onChatClosed(chatId)
        interactor.setChatInactive()
        draftController.flush()
        dropRecording()
        super.onCleared()
    }

    override fun onMessageChange(message: String) {
        messageInputState.updateInput(message)
    }

    override fun onBackClick() {
        if (voiceRecordingController.state.value != null) {
            menuState.update { it.copy(isVisible = true, type = ChatMenuType.DiscardVoice) }
        } else {
            router.back()
        }
    }

    override fun onVoiceDiscardConfirm() {
        dropRecording()
        onCloseMenu()
        router.back()
    }

    override fun onMessageRevealComplete(messageId: ChatMessageId) = launchUnit {
        val message = gatedDomainMessages.value.visibleMessages.find { it.id == messageId } ?: return@launchUnit
        revealedUpTo.value = message.timestamp
        interactor.setLastRevealedTimestamp(chatId, message.timestamp)

        val allRevealed = interactor.subscribeMessages(chatId).first().none { it.timestamp > message.timestamp && it.animatesReveal }
        if (allRevealed) scrollToPosition.emit(NEWEST_MESSAGE_POSITION)
    }

    private fun seedMessageRevealProgress() = launchUnit {
        revealedUpTo.value = interactor.getLastRevealedTimestamp(chatId) ?: 0L
    }

    private fun gateMessageReveal(
        domainMessages: List<ChatMessage>,
        animates: Boolean,
        revealedUpTo: Timestamp?,
    ): GatedMessages {
        if (!animates) return GatedMessages(visibleMessages = domainMessages, revealingMessageId = null, revealComplete = true)
        if (revealedUpTo == null) return GatedMessages(visibleMessages = emptyList(), revealingMessageId = null, revealComplete = false)

        val revealing = domainMessages
            .filter { it.timestamp > revealedUpTo && it.animatesReveal }
            .minByOrNull { it.timestamp }
        val visible = if (revealing == null) {
            domainMessages
        } else {
            domainMessages.filter { it.timestamp <= revealing.timestamp }
        }
        return GatedMessages(visibleMessages = visible, revealingMessageId = revealing?.id, revealComplete = revealing == null)
    }

    override fun onPayClick() = launchUnit {
        val inputState = (chatInputStateType.first() as? ChatUserInputState.SendMessage) ?: return@launchUnit
        val paymentAddress = when (val paymentState = inputState.paymentState) {
            is ChatUserInputState.SendMessage.Payment.Available -> paymentState.paymentAddress
            else -> return@launchUnit
        }
        val username = chatDisplay.awaitLoaded().username

        val extractedAddressParcel = ExtractedAddressParcel(
            display = username,
            type = ExtractedAddress.DisplayType.USERNAME,
            accountId = paymentAddress.value
        )
        router.openEnterAmount(
            SendEnterAmountPayload(
                showTransactionResult = false,
                transferMethod = TransferMethodPayload.CoinsViaChat(extractedAddressParcel),
                amountPreset = null,
            )
        )
    }

    override fun onSendMessageClick() {
        val sendableMessageState = chatInputUiState.value.sendableMessageState() ?: return
        val text = sendableMessageState.sendableMessageText() ?: return

        launch {
            val inputType = chatInputStateType.first()
            val inputRelation = sendableMessageState.relation

            messageInputState.clear()

            when (inputType) {
                ChatUserInputState.SendChatRequest -> {
                    if (inputRelation.isNotNone()) {
                        Timber.w("Unexpected input relation for chat request: $inputRelation. It will be ignored")
                    }

                    sendChatRequest(text, inputRelation)
                }

                is ChatUserInputState.SendMessage -> sendMessageToActiveChat(text, inputRelation)

                ChatUserInputState.AcceptChatRequest,
                ChatUserInputState.UnblockUser,
                ChatUserInputState.IdentitySigningConsentRequired,
                ChatUserInputState.Nothing,
                ChatUserInputState.PeerLeft,
                ChatUserInputState.ChatRequestCancelled,
                ChatUserInputState.ChatRemoved,
                ChatUserInputState.UserDeclinedChatRequest,
                ChatUserInputState.WaitChatRequestApproval -> {
                    Timber.w("Unexpected chat input state received: $inputType")
                }
            }

            val sent = inputType == ChatUserInputState.SendChatRequest || inputType is ChatUserInputState.SendMessage
            if (sent && interactor.shouldExplainNoPush(chatId)) {
                menuState.update { it.copy(isVisible = true, type = ChatMenuType.NoPushInfo) }
            }
        }
    }

    override fun setChatActive() {
        interactor.setChatActive(chatId)
    }

    override fun setChatInactive() {
        // Android gives silence to apps in the background, so the recording ends here and waits to be sent.
        voiceRecordingController.finish()
        interactor.setChatInactive()
    }

    override fun onClearReply() {
        messageInputState.update { it.copy(relation = InputMessageRelation.None) }
    }

    override fun onCloseMenu() {
        menuState.update { it.copy(isVisible = false) }
    }

    override fun onLeaveChatRequest() = launchUnit {
        val username = chatDisplay.awaitLoaded().username
        menuState.update { it.copy(type = ChatMenuType.LeaveConfirmation(username)) }
    }

    override fun onLeaveChatConfirm() = launchUnit {
        interactor.leaveChat(chatId)
            .onFailure { showPresentationError(UnexpectedPresentationError(it)) }
    }

    override fun onBlockUserRequest() = launchUnit {
        val username = chatDisplay.awaitLoaded().username
        menuState.update { it.copy(type = ChatMenuType.BlockConfirmation(username)) }
    }

    override fun onBlockUserConfirm() = launchUnit {
        interactor.blockUser(chatId)
            .onSuccess { router.back() }
            .onFailure { showPresentationError(UnexpectedPresentationError(it)) }
    }

    override fun onUnblockUserClick() = launchUnit {
        interactor.unblockUser(chatId)
            .onFailure { showPresentationError(UnexpectedPresentationError(it)) }
    }

    override fun onAllowIdentitySigningClick() = launchUnit {
        interactor.allowIdentitySigning(chatId)
            .onFailure { showPresentationError(UnexpectedPresentationError(it)) }
    }

    override fun onDeclineIdentitySigningClick() = launchUnit {
        interactor.declineIdentitySigning(chatId)
            .onFailure { showPresentationError(UnexpectedPresentationError(it)) }
    }

    override fun onStartCallClick(withVideo: Boolean) = launchUnit {
        if (interactor.needsCallNotice(chatId)) {
            menuState.update { it.copy(isVisible = true, type = ChatMenuType.CallNotice(withVideo)) }
        } else {
            startCall(withVideo)
        }
    }

    override fun onCallNoticeAccepted(withVideo: Boolean) = launchUnit {
        interactor.acceptCallNotice(chatId)
        onCloseMenu()
        startCall(withVideo)
    }

    private suspend fun startCall(withVideo: Boolean) {
        val permissions = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            if (withVideo) add(Manifest.permission.CAMERA)
        }
        val result = permissionAsker.askPermission(*permissions.toTypedArray())

        if (result == PermissionResult.GRANTED) {
            val username = chatDisplay.awaitLoaded().username
            when (interactor.initiateCall(chatId, username, withVideo)) {
                InitiateCallResult.DONE -> Unit
                InitiateCallResult.BUSY_IN_ANOTHER_CHAT ->
                    showPresentationError(BusyInAnotherChatPresentationError())
            }
        }

        onCloseMenu()
    }

    override fun onMenuClick() = launchUnit {
        val customRenderer = menuRenderer.value
        val type = if (customRenderer != null) {
            ChatMenuType.Custom(customRenderer)
        } else {
            val chatInputState = chatInputStateType.first()
            val actions = menuActionsProvider.getChatMenuActions(
                userInputState = chatInputState,
                chatId = chatId,
                isPinned = interactor.isChatPinned(chatId),
                isHidden = interactor.isChatHidden(chatId),
                hasScheduled = interactor.scheduledMessagesOf(chatId).isNotEmpty(),
            )
            ChatMenuType.MainMenu(actions)
        }

        menuState.update { it.copy(isVisible = true, type = type) }
    }

    override val canSendViewOnce: Boolean = chatId.chatVariant() is ChatVariant.Contact || interactor.isGroup(chatId)

    override val peerUsesSayLo = interactor.observePeerUsesSayLo(chatId).stateInBackground(initialValue = null)

    override fun onSayLoMenuAction(action: ChatMenuAction) = launchUnit {
        val type = when (action) {
            ChatMenuAction.DISAPPEARING -> ChatMenuType.DisappearingTimer(interactor.disappearingTimer(chatId))
            ChatMenuAction.SECURITY_CHECK -> interactor.securityCode(chatId)?.let { (code, verified) -> ChatMenuType.SecurityCheck(code, verified) }
            ChatMenuAction.NEW_POLL -> ChatMenuType.PollComposer
            ChatMenuAction.GROUP_MEMBERS -> {
                openGroupId.value = SayLoGroupsExtension.groupIdOf(chatId)
                null
            }
            ChatMenuAction.PIN_CHAT -> {
                if (!interactor.pinChat(chatId)) showMessage(RCommon.string.chat_pin_limit)
                null
            }
            ChatMenuAction.UNPIN_CHAT -> {
                interactor.unpinChat(chatId)
                null
            }
            ChatMenuAction.HIDE_CHAT -> if (interactor.hasHiddenChatsPin()) {
                interactor.setChatHidden(chatId, hidden = true)
                null
            } else {
                ChatMenuType.HideNeedsPin
            }
            ChatMenuAction.UNHIDE_CHAT -> {
                interactor.setChatHidden(chatId, hidden = false)
                null
            }
            ChatMenuAction.SCHEDULED_MESSAGES -> scheduledMessagesMenu()
            else -> null
        }
        if (type != null) {
            menuState.update { it.copy(isVisible = true, type = type) }
        } else {
            onCloseMenu()
        }
    }

    override val openGroupId = MutableStateFlow<String?>(null)

    override val groupId: String? = SayLoGroupsExtension.groupIdOf(chatId)

    override val contactId: String? = (chatId.chatVariant() as? ChatVariant.Contact)?.contactAccountId?.hex()

    override fun onGroupClosed(hasLeft: Boolean) {
        openGroupId.value = null
        if (hasLeft) router.back()
    }

    override fun onDisappearingTimerSelected(seconds: Int) {
        interactor.setDisappearingTimer(chatId, seconds)
        onCloseMenu()
    }

    override fun onMakeChatPrivateAgain() = launchUnit {
        interactor.makeChatPrivateAgain(chatId).logFailure("Failed to make the chat private again")
        onCloseMenu()
    }

    override fun onScanSecurityCode() {
        onCloseMenu()
        router.openScanQr()
    }

    override fun onSecurityVerifiedChange(verified: Boolean) = launchUnit {
        interactor.setSecurityVerified(chatId, verified)
        val refreshed = interactor.securityCode(chatId)
        if (refreshed != null) {
            menuState.update { it.copy(type = ChatMenuType.SecurityCheck(refreshed.first, refreshed.second)) }
        }
    }

    override fun onPollSubmit(question: String, options: List<String>) = launchUnit {
        onCloseMenu()
        interactor.createPoll(chatId, question, options)
            .logFailure("Poll not created")
            .onFailure { showPresentationError(UnexpectedPresentationError(it)) }
    }

    override fun onSendLongPress() = launchUnit {
        if (isTelegramChat) return@launchUnit
        if (chatInputStateType.first() !is ChatUserInputState.SendMessage) return@launchUnit
        val relation = chatInputUiState.value.sendableMessageState()?.relation ?: return@launchUnit
        if (relation is InputMessageRelation.Edit) return@launchUnit
        menuState.update { it.copy(isVisible = true, type = ChatMenuType.SendOptions) }
    }

    override fun onSendViewOnce() = launchUnit {
        val taken = takeSpecialSendInput() ?: return@launchUnit
        interactor.sendTextMessage(chatId = chatId, text = taken.inputMessage, replyToMessageId = taken.relation.repliedMessageId(), viewOnce = true)
            .onFailure { onSendFailed(taken, it) }
    }

    override fun onViewOnceOpen(messageId: ChatMessageId) = launchUnit {
        interactor.openViewOnce(chatId, messageId)
    }

    override fun onChatHidden() = interactor.onChatClosed(chatId)

    override fun onSendPhoto(viewOnce: Boolean) = launchUnit {
        val type = menuState.value.type as? ChatMenuType.PhotoSendOptions ?: return@launchUnit
        if (!menuState.value.isVisible) return@launchUnit
        onCloseMenu()
        sendPickedAttachment(type.photo, viewOnce)
    }

    override fun onScheduleSend(delayMillis: Long) = launchUnit {
        val taken = takeSpecialSendInput() ?: return@launchUnit
        interactor.scheduleTextMessage(chatId, taken.inputMessage, System.currentTimeMillis() + delayMillis, taken.relation.repliedMessageId())
        showMessage(RCommon.string.schedule_send_confirmed)
    }

    override fun onCancelScheduled(id: String) {
        interactor.cancelScheduledMessage(id)
        val remaining = scheduledMessagesMenu()
        if (remaining.messages.isEmpty()) onCloseMenu() else menuState.update { it.copy(type = remaining) }
    }

    private fun scheduledMessagesMenu() = ChatMenuType.ScheduledMessages(
        interactor.scheduledMessagesOf(chatId).map { ScheduledMessageUiModel(it.id, it.text, it.sendAt) }.toImmutableList()
    )

    private suspend fun takeSpecialSendInput(): ChatSendMessageInputState? {
        onCloseMenu()
        if (chatInputStateType.first() !is ChatUserInputState.SendMessage) return null
        val state = chatInputUiState.value.sendableMessageState() ?: return null
        val text = state.sendableMessageText() ?: return null
        messageInputState.clear()
        return state.copy(inputMessage = text)
    }

    /** Gives back what was typed, unless something else is being written already. */
    private fun onSendFailed(typed: ChatSendMessageInputState, error: Throwable) {
        messageInputState.update { current -> if (current == ChatSendMessageInputState()) typed else current }
        showPresentationError(UnexpectedPresentationError(error))
    }

    override fun onPrivacyWarningClick() {
        menuState.update { it.copy(isVisible = true, type = ChatMenuType.PrivacyDisclaimer) }
    }

    override fun onCopyUsernameClick() = launchUnit {
        val displayModel = chatDisplay.awaitLoaded()
        clipboardService.setPrimaryClip(displayModel.username.substringAfter(" · ").removeSuffix(" ✓"))
        onCloseMenu()
    }

    override fun onUnreadMessageVisible(message: ChatMessageUiModel) = launchUnit {
        lastReadMessageTimestamp.update { max(it, message.timestamp) }
    }

    override fun onClearEdit() {
        messageInputState.update { it.copy(relation = InputMessageRelation.None, inputMessage = "") }
    }

    override fun onMessageAction(action: MessageAction) {
        when (action) {
            is MessageAction.LongPress -> {
                messagePopupSection.update {
                    MessagePopUpSelection.actions(action.message.id)
                }
            }

            is MessageAction.Press -> handleMessagePress(action.message)

            is MessageAction.Reply -> launchUnit {
                replyToMessage(action.message)
                messagePopupSection.update { null }
            }

            is MessageAction.Copy -> {
                clipboardService.setPrimaryClip(action.text)
                messagePopupSection.update { null }
            }

            is MessageAction.Forward -> forwardMessage(action)

            is MessageAction.Edit -> {
                startEditMessage(action.message.id, action.text)
                messagePopupSection.update { null }
            }

            is MessageAction.Reaction -> {
                toggleReaction(action.message.id, action.emoji)
                messagePopupSection.update { null }
            }

            is MessageAction.ShowReactionDetails -> {
                messagePopupSection.update { MessagePopUpSelection.reactionDetails(action.message.id) }
            }

            is MessageAction.ReplyPreviewTap -> scrollToMessage(action.messageId)
            is MessageAction.ViewEditHistory -> {
                messagePopupSection.update { null }
                showMessageHistory(action.message.id)
            }

            is MessageAction.DismissActionMenu -> {
                messagePopupSection.update { null }
            }

            is MessageAction.ReclaimPayment -> reclaimPayment(action.message.id)

            is MessageAction.Delete -> askHowToDelete(action.message)

            is MessageAction.Resend -> askToResend(action.message.id)
        }
    }

    private fun forwardMessage(action: MessageAction.Forward) = launchUnit {
        messagePopupSection.update { null }

        val forwarded = interactor.prepareForward(chatId, action.message.id, action.text) ?: return@launchUnit
        router.openShareToChat(
            ShareToChatPayload(
                sessionId = forwarded.sessionId.value,
                sources = listOfNotNull(forwarded.uri),
                declaredMimeType = forwarded.mimeType,
            )
        )
    }

    private fun askToResend(messageId: ChatMessageId) {
        messagePopupSection.update { null }

        if (interactor.mayHaveReachedTelegram(messageId)) {
            menuState.update { it.copy(isVisible = true, type = ChatMenuType.TelegramResend(messageId)) }
        } else {
            resendToTelegram(messageId)
        }
    }

    override fun onTelegramResendConfirm() {
        val menu = menuState.value
        val messageId = (menu.type as? ChatMenuType.TelegramResend)?.messageId ?: return
        if (!menu.isVisible) return
        onCloseMenu()

        resendToTelegram(messageId)
    }

    private fun resendToTelegram(messageId: ChatMessageId) = launchUnit {
        interactor.resendToTelegram(chatId, messageId)
            .onFailure { showPresentationError(UnexpectedPresentationError(it)) }
    }

    private fun MessagePopUpUiState.ActionMenu.forTelegram(inputState: ChatUserInputState) = copy(
        canLeaveReactions = false,
        allowedMenuActions = menuActionsProvider.getTelegramMessageActions(message, allowedMenuActions, inputState).toImmutableList(),
    )

    private fun askHowToDelete(message: ChatMessageUiModel) = launchUnit {
        messagePopupSection.update { null }

        val isGroup = interactor.isGroup(chatId)
        val canReachOthers = chatInputStateType.first().canSendMessage()
        val canDeleteForEveryone = !isTelegramChat && message.isOutgoing() && canReachOthers && message.status != ChatMessageUiModel.Status.FAILED

        // Removing it only here before it arrives would stop the delivery without telling anyone.
        val isWaitingForDelivery = !isGroup &&
            (message.status == ChatMessageUiModel.Status.PENDING || message.status == ChatMessageUiModel.Status.SENT)

        val type = ChatMenuType.DeleteMessage(
            messageId = message.id,
            isGroup = isGroup,
            canDeleteForMe = !canDeleteForEveryone || !isWaitingForDelivery,
            canDeleteForEveryone = canDeleteForEveryone,
        )
        menuState.update { it.copy(isVisible = true, type = type) }
    }

    override fun onDeleteMessageForMe() = deleteSelectedMessage(interactor::deleteForMe)

    override fun onDeleteMessageForEveryone() = deleteSelectedMessage(interactor::deleteForEveryone)

    private fun deleteSelectedMessage(delete: suspend (ChatId, ChatMessageId) -> Result<Unit>) = launchUnit {
        val menu = menuState.value
        val messageId = (menu.type as? ChatMenuType.DeleteMessage)?.messageId ?: return@launchUnit
        if (!menu.isVisible) return@launchUnit
        onCloseMenu()

        delete(chatId, messageId).onFailure { showPresentationError(UnexpectedPresentationError(it)) }
    }

    private fun reclaimPayment(messageId: ChatMessageId) = launchUnit {
        reclaimRequestedMessageIds.update { it + messageId }

        interactor.reclaimPayment(chatId, messageId)
            .onFailure { showPresentationError(it.asReclaimHandedOffCoinsError().toPresentationError()) }

        reclaimRequestedMessageIds.update { it - messageId }
    }

    override fun onAcceptChatRequest() = launchUnit {
        val contactAccountId = chatId.contactOrNull()?.contactAccountId ?: return@launchUnit

        chatRequestAnswerProgress.value = ChatRequestAnswerProgress.Accepting

        interactor.acceptIncomingRequest(contactAccountId)
            .onFailure {
                chatRequestAnswerProgress.value = ChatRequestAnswerProgress.None
                showPresentationError(it.asChatRequestError().toPresentationError())
            }
    }

    override fun onDeclineChatRequest() = launchUnit {
        val username = chatDisplay.awaitLoaded().username
        menuState.update { it.copy(isVisible = true, type = ChatMenuType.DeclineRequestConfirmation(username)) }
    }

    override fun onDeclineChatRequestConfirm() = launchUnit {
        val menu = menuState.value
        if (!menu.isVisible || menu.type !is ChatMenuType.DeclineRequestConfirmation) return@launchUnit
        onCloseMenu()

        val contactAccountId = chatId.contactOrNull()?.contactAccountId ?: return@launchUnit

        chatRequestAnswerProgress.value = ChatRequestAnswerProgress.Declining

        interactor.declineIncomingRequest(contactAccountId)
            .onFailure {
                chatRequestAnswerProgress.value = ChatRequestAnswerProgress.None
                showPresentationError(it.asChatRequestError().toPresentationError())
            }
    }

    override fun onCancelChatRequestClick() = launchUnit {
        val username = chatDisplay.awaitLoaded().username
        menuState.update { it.copy(isVisible = true, type = ChatMenuType.CancelRequestConfirmation(username)) }
    }

    override fun onCancelChatRequestConfirm() = launchUnit {
        val contactAccountId = chatId.contactOrNull()?.contactAccountId ?: return@launchUnit

        menuState.update { it.copy(isVisible = false) }
        interactor.cancelOutgoingRequest(contactAccountId)
            .onFailure { showPresentationError(UnexpectedPresentationError(it)) }
    }

    override fun onAttachClick() = launchUnit {
        val cameraPermissionGranted = permissionAsker.askPermission(Manifest.permission.CAMERA) == PermissionResult.GRANTED
        attachmentExecutor.setCameraAllowed(cameraPermissionGranted)

        attachmentExecutor.execute()
            .onSuccess { attachmentResult ->
                if (attachmentResult == null) return@onSuccess

                if (chatInputStateType.first().isPeerLeft()) {
                    showPresentationError(PeerLeftChatPresentationError(chatDisplay.awaitLoaded().username))
                    return@onSuccess
                }

                if (canSendViewOnce && attachmentResult.mimeType.startsWith(IMAGE_MIME_PREFIX)) {
                    menuState.update { it.copy(isVisible = true, type = ChatMenuType.PhotoSendOptions(attachmentResult)) }
                } else {
                    sendPickedAttachment(attachmentResult, viewOnce = false)
                }
            }
            .onFailure {
                showPresentationError(it.asAttachmentError().toPresentationError())
            }
    }

    override fun onKeyboardImage(image: KeyboardImage) = launchUnit {
        attachmentExecutor.describe(image.uri, image.mimeType)
            .onSuccess { sendPickedAttachment(it, viewOnce = false) }
            .onFailure { showPresentationError(it.asAttachmentError().toPresentationError()) }
        image.release()
    }

    private suspend fun sendPickedAttachment(attachment: AttachmentResult, viewOnce: Boolean) {
        val inputState = messageInputState.value
        val text = inputState.inputMessage.trim().takeIf { it.isNotEmpty() }
        val replyToMessageId = (inputState.relation as? InputMessageRelation.Reply)?.preview?.messageId

        messageInputState.clear()

        sendAttachmentMessage(attachment, text, replyToMessageId, viewOnce)
    }

    override val voiceRecording = voiceRecordingController.state

    private var isSendingVoice = false

    override fun onVoiceStart() = launchUnit {
        if (permissionAsker.askPermission(Manifest.permission.RECORD_AUDIO) != PermissionResult.GRANTED) return@launchUnit

        voiceRecordingController.start(this@ChatFeedViewModel)
            .logFailure("Voice recording did not start")
            .onFailure { showPresentationError(UnexpectedPresentationError(it)) }
    }

    override fun onVoiceDiscard() = dropRecording()

    override fun onVoiceWrite() = dictate(dictationController::write)

    override fun onVoiceDownloadAndWrite() = dictate(dictationController::downloadAndWrite)

    private fun dictate(write: (Uri) -> Unit) {
        if (isSendingVoice) return
        val recording = voiceRecordingController.finish()
        if (recording == null) dropRecording() else write(fileProvider.uriOf(recording))
    }

    private fun putDictationInInput() = launchUnit {
        voiceDictation.filterIsInstance<VoiceTranscript.Written>().collect { dictation ->
            val typed = messageInputState.value.inputMessage
            val message = if (typed.isBlank()) dictation.text else "$typed ${dictation.text}"

            // Words that don't fit stay with their recording, which can still be sent.
            if (message.length <= MAX_CHAT_MESSAGE_LENGTH) {
                messageInputState.updateInput(message)
                dropRecording()
            }
        }
    }

    private fun dropRecording() {
        dictationController.forget()
        voiceRecordingController.discard()
    }

    override fun onVoiceSend() = launchUnit {
        if (isSendingVoice) return@launchUnit
        val recording = voiceRecordingController.finish()
        if (recording == null) {
            dropRecording()
            return@launchUnit
        }

        isSendingVoice = true
        dictationController.forget()
        interactor.sendAttachmentMessage(
            chatId = chatId,
            contentUri = fileProvider.uriOf(recording),
            mimeType = VOICE_MIME_TYPE,
            fileSize = recording.length().bytes,
            text = null,
            replyToMessageId = (messageInputState.value.relation as? InputMessageRelation.Reply)?.preview?.messageId,
            viewOnce = false,
        )
            .onSuccess {
                dropRecording()
                onClearReply()
            }
            .onFailure { showPresentationError(it.asAttachmentError().toPresentationError()) }
        isSendingVoice = false
    }

    private suspend fun sendAttachmentMessage(
        attachmentResult: AttachmentResult,
        text: String?,
        replyToMessageId: ChatMessageId?,
        viewOnce: Boolean,
    ) {
        interactor.sendAttachmentMessage(
            chatId = chatId,
            contentUri = attachmentResult.uri,
            mimeType = attachmentResult.mimeType,
            fileSize = attachmentResult.size,
            text = text,
            replyToMessageId = replyToMessageId,
            viewOnce = viewOnce,
            fileName = attachmentResult.fileName,
        ).onFailure {
            showPresentationError(it.asAttachmentError().toPresentationError())
        }
    }

    private suspend fun sendChatRequest(welcomeText: String, relation: InputMessageRelation) {
        val chatRequest = openChatRequest as? OpenChatRequest.StartChatWithContact
        if (chatRequest == null) {
            Timber.e("Expected open chat request to be StartChatWithContact, but got: $openChatRequest")
            return
        }

        interactor.sendContactRequest(openChatRequest, welcomeText)
            .logFailure("Failed to send contact request")
            .onFailure { onSendFailed(ChatSendMessageInputState(welcomeText, relation), it) }
    }

    private suspend fun sendMessageToActiveChat(messageText: String, relation: InputMessageRelation) {
        val result = when (relation) {
            is InputMessageRelation.Edit -> if (messageText != relation.originalText) {
                interactor.sendEdit(
                    chatId = chatId,
                    messageId = relation.messageId,
                    newText = messageText
                )
            } else {
                Result.success(Unit)
            }

            is InputMessageRelation.Reply -> {
                interactor.sendTextMessage(
                    chatId = chatId,
                    text = messageText,
                    replyToMessageId = relation.preview.messageId
                )
            }

            InputMessageRelation.None -> {
                interactor.sendTextMessage(
                    chatId = chatId,
                    text = messageText,
                    replyToMessageId = null
                )
            }
        }
        result.onFailure { onSendFailed(ChatSendMessageInputState(messageText, relation), it) }
    }

    private fun jumpToTargetMessageIfNeeded() {
        val messageId = payload.targetMessageId ?: return

        launchUnit {
            chatMessagesState.first { state -> state.dataOrNull?.messages.orEmpty().any { it.id == messageId } }
            scrollToMessage(messageId)
        }
    }

    private fun scrollToMessage(messageId: String) {
        chatMessagesState.value.onLoaded { state ->
            val scrollIndex = state.messages.indexOfFirst { it.id == messageId }.collectionIndexOrNull()

            if (scrollIndex != null) {
                _highlightEvents.trySend(
                    HighlightedMessage(
                        messageId = messageId,
                        scrollIndex = scrollIndex
                    )
                )
            }
        }
    }

    private fun startEditMessage(messageId: ChatMessageId, currentText: String) {
        messageInputState.update {
            it.copy(
                relation = InputMessageRelation.Edit(messageId, currentText),
                inputMessage = currentText
            )
        }
    }

    private fun showMessageHistory(messageId: ChatMessageId) = launchUnit {
        val history = interactor.getEditHistory(chatId, messageId)
            .map { MessageRevisionUiModel(text = it.text, timestamp = it.timestamp) }

        if (history.isEmpty()) return@launchUnit

        val sortedHistory = history.sortedByDescending { it.timestamp }
        val current = sortedHistory.first()
        val pastRevisions = sortedHistory.drop(1).toImmutableList()

        menuState.update {
            it.copy(
                isVisible = true,
                type = ChatMenuType.MessageHistory(
                    current = current,
                    history = pastRevisions
                )
            )
        }
    }

    private fun toggleReaction(messageId: String, emoji: String) = launchUnit {
        val messageReactions = reactions.first()[messageId].orEmpty()
        val existingUserReaction = messageReactions.find { it.origin.isUser() }

        if (existingUserReaction != null) {
            interactor.removeUserReaction(chatId, existingUserReaction)
        }

        if (existingUserReaction?.content?.emoji != emoji) {
            interactor.addUserReaction(
                chatId = chatId,
                messageId = messageId,
                content = ChatMessageReactionContent(emoji)
            )
        }
    }

    private fun replyToMessage(message: ChatMessageUiModel) = launchUnit {
        val reply = messageUiMapper
            .createReplyRelationFor(message, originDisplayResolver.first())
            ?: return@launchUnit

        messageInputState.update { it.copy(relation = reply) }
    }

    private fun handleMessagePress(message: ChatMessageUiModel) {
        when (message) {
            is ChatMessageUiModel.Call -> {
                val withVideo = message.purpose == ChatMessageUiModel.Call.Purpose.VIDEO_CALL

                when (message.state) {
                    is ChatMessageUiModel.Call.State.Ongoing,
                    is ChatMessageUiModel.Call.State.Missed,
                    is ChatMessageUiModel.Call.State.Canceled,
                    is ChatMessageUiModel.Call.State.Declined -> onStartCallClick(withVideo)

                    is ChatMessageUiModel.Call.State.Ringing,
                    is ChatMessageUiModel.Call.State.Ended -> Unit
                }
            }

            else -> Unit
        }
    }

    private fun closeScreenWhenChatRemoved() {
        chatInputStateType
            .filter { it is ChatUserInputState.ChatRemoved }
            .onEach { router.back() }
            .launchIn(this)
    }

    private fun markNonDisplayableMessagesAsRead() = launchUnit {
        interactor.markNonDisplayableMessagesAsRead(chatId)
    }

    private fun handleMarkMessagesAsReadTrigger() {
        lastReadMessageTimestamp
            .debounce(500.milliseconds)
            .onEach { timestamp ->
                if (timestamp > 0) interactor.markMessagesAsReadUpToTimestamp(chatId, timestamp)
            }
            .launchIn(this)
    }
}

private fun MutableStateFlow<ChatSendMessageInputState>.clear() {
    update { ChatSendMessageInputState() }
}

private fun MutableStateFlow<ChatSendMessageInputState>.updateInput(message: String) {
    update { it.copy(inputMessage = message.take(MAX_CHAT_MESSAGE_LENGTH)) }
}

private fun <T> Flow<T>.withLastContentKept(keepsLastContent: Flow<Boolean>, hasContent: (T) -> Boolean): Flow<T> {
    val withLastContent = runningFold<T, Pair<T, T>?>(null) { previous, value ->
        value to (if (hasContent(value)) value else previous?.second ?: value)
    }.filterNotNull()

    return combine(withLastContent, keepsLastContent) { (latest, lastWithContent), keeps ->
        if (keeps) lastWithContent else latest
    }
}

private fun InputMessageRelation.repliedMessageId(): ChatMessageId? = (this as? InputMessageRelation.Reply)?.preview?.messageId

private fun MessagePopUpUiState.ActionMenu.withoutForward() =
    copy(allowedMenuActions = allowedMenuActions.filterNot { it is AllowedMessageMenuAction.Forward }.toImmutableList())

private data class GatedMessages(
    val visibleMessages: List<ChatMessage>,
    val revealingMessageId: ChatMessageId?,
    val revealComplete: Boolean,
)

// Text/RichText render as animated (typing) bubbles that report reveal completion; other content
// (custom renderers, payments, system events) appears instantly and must not gate the reveal.
private val ChatMessage.animatesReveal: Boolean
    get() = content is ChatMessage.Content.Text || content is ChatMessage.Content.RichText
