package io.paritytech.polkadotapp.feature_chats_impl.presentation.feed

import io.paritytech.polkadotapp.common.data.storage.file.FileProvider
import io.paritytech.polkadotapp.feature_chats_impl.data.voice.VoiceRecorder
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.voice.DictationController
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.voice.VoiceRecordingController
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.voice.VoiceTranscript
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.voice.VoiceTranscriptController
import io.paritytech.polkadotapp.test_shared.thenSuspend
import kotlinx.coroutines.awaitCancellation
import io.paritytech.polkadotapp.feature_chats_impl.data.hop.anyChatId
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import io.paritytech.polkadotapp.common.domain.model.AccountId
import io.paritytech.polkadotapp.common.domain.model.toDataByteArray
import io.paritytech.polkadotapp.common.presentation.clipboard.ClipboardService
import io.paritytech.polkadotapp.common.presentation.loading.LoadingState
import io.paritytech.polkadotapp.common.utils.permissions.PermissionAsker
import io.paritytech.polkadotapp.common.utils.permissions.PermissionResult
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageId
import io.paritytech.polkadotapp.feature_chats_api.presentation.model.ChatFeedPayload
import io.paritytech.polkadotapp.feature_chats_impl.ChatsRouter
import io.paritytech.polkadotapp.feature_chats_impl.domain.interactors.ChatFeedInteractor
import io.paritytech.polkadotapp.feature_chats_impl.domain.models.ChatAvatar
import io.paritytech.polkadotapp.feature_chats_impl.domain.models.ChatDisplay
import io.paritytech.polkadotapp.feature_chats_impl.domain.models.ChatUserInputState
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.draft.ChatDraftController
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.mappers.ChatMessageUiMapper
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.models.ChatInputUiState
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.models.ChatMenuType
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.utils.AttachmentExecutor
import io.paritytech.polkadotapp.test_shared.TestCoroutineDispatchers
import io.paritytech.polkadotapp.test_shared.any
import io.paritytech.polkadotapp.test_shared.eq
import io.paritytech.polkadotapp.test_shared.whenever
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito.RETURNS_DEFAULTS
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.withSettings
import java.io.File
import kotlin.time.Duration.Companion.seconds

private const val USERNAME = "Maxwell.42"
private val STATE_TIMEOUT = 1.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class ChatFeedViewModelTest {
    private val contactAccountId: AccountId = ByteArray(32) { 7 }.toDataByteArray()
    private val chatDisplay = MutableSharedFlow<Result<ChatDisplay>>(replay = 1)
    private val userInputState = MutableStateFlow<ChatUserInputState>(ChatUserInputState.AcceptChatRequest)

    private val router: ChatsRouter = mock(ChatsRouter::class.java)
    private val interactor: ChatFeedInteractor = mockWithIdleFlows()
    private val draftControllerFactory: ChatDraftController.Factory = mock(ChatDraftController.Factory::class.java)

    private val voiceRecorder: VoiceRecorder = mock(VoiceRecorder::class.java)
    private val permissionAsker = object : PermissionAsker {
        override fun getPermissionState(permission: String) = PermissionResult.GRANTED
        override suspend fun askPermission(vararg permissions: String) = PermissionResult.GRANTED
        override fun askPermission(vararg permissions: String, onResult: (PermissionResult) -> Unit) = onResult(PermissionResult.GRANTED)
    }
    private val fileProvider: FileProvider = mock(FileProvider::class.java)
    private val transcript = MutableStateFlow<VoiceTranscript?>(null)
    private val transcripts = object : VoiceTranscriptController {
        override fun observe(messageId: ChatMessageId) = transcript
        override fun write(messageId: ChatMessageId, recording: Uri) = Unit
        override fun downloadAndWrite(messageId: ChatMessageId, recording: Uri) = Unit
        override fun forget(messageId: ChatMessageId) = Unit
    }

    private lateinit var viewModel: ChatFeedViewModel

    @Before
    fun setUp() = runBlocking<Unit> {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        whenever(interactor.observeChatDisplay(any())).thenReturn(chatDisplay)
        whenever(interactor.awaitChatForbidden(anyChatId())).thenSuspend { awaitCancellation() }
        whenever(interactor.subscribeUserInputState(any())).thenReturn(userInputState)
        whenever(interactor.observeTelegramPause(anyChatId())).thenReturn(flowOf(null))
        whenever(interactor.declineIncomingRequest(any())).thenReturn(Result.success(Unit))
        whenever(draftControllerFactory.create(any(), any(), any())).thenReturn(mock(ChatDraftController::class.java))
        viewModel = createViewModel()
        withLoadedChatDisplay()
    }

    @After
    fun tearDown() {
        viewModel.viewModelScope.cancel()
        Dispatchers.resetMain()
    }

    @Test
    fun `decline asks first and declines once on confirm`() = runBlocking<Unit> {
        viewModel.onDeclineChatRequest()
        assertDeclineConfirmationShown()
        verifyNotDeclined()

        viewModel.onDeclineChatRequestConfirm()
        viewModel.onDeclineChatRequestConfirm()

        verify(interactor).declineIncomingRequest(eq(contactAccountId))

        userInputState.value = ChatUserInputState.ChatRemoved
        verify(router).back()
    }

    @Test
    fun `dictated words go to the text field and the recording is dropped`() = runBlocking<Unit> {
        withDictation()

        transcript.value = VoiceTranscript.Written("ciao a tutti")

        assertEquals("ciao a tutti", typedText())
        assertEquals(null, viewModel.voiceRecording.value)
    }

    @Test
    fun `dictated words that do not fit keep the recording`() = runBlocking<Unit> {
        withDictation()

        transcript.value = VoiceTranscript.Written("a".repeat(501))

        assertEquals("", typedText())
        assertEquals(false, viewModel.voiceRecording.value?.isCapturing)
    }

    private suspend fun withDictation() {
        userInputState.value = ChatUserInputState.SendMessage(ChatUserInputState.SendMessage.Payment.NotAvailable, attachmentsSupported = true)
        whenever(voiceRecorder.start()).thenReturn(Result.success(Unit))
        whenever(voiceRecorder.stop()).thenReturn(File("voice.m4a"))
        whenever(fileProvider.uriOf(any())).thenReturn(mock(Uri::class.java))

        viewModel.onVoiceStart()
        viewModel.onVoiceWrite()
    }

    private suspend fun typedText(): String = withTimeout(STATE_TIMEOUT) {
        viewModel.chatInputUiState.filterIsInstance<ChatInputUiState.SendMessage>().first().messageState.inputMessage
    }

    private suspend fun withLoadedChatDisplay() {
        chatDisplay.emit(Result.success(ChatDisplay(USERNAME, ChatAvatar.Account(USERNAME, themeSeed = contactAccountId.value))))
        withTimeout(STATE_TIMEOUT) { viewModel.chatDisplay.first { it is LoadingState.Loaded } }
    }

    private suspend fun assertDeclineConfirmationShown() {
        val state = withTimeout(STATE_TIMEOUT) { viewModel.menuState.first { it.isVisible } }
        assertEquals(ChatMenuType.DeclineRequestConfirmation(USERNAME), state.type)
    }

    private suspend fun verifyNotDeclined() {
        verify(interactor, never()).declineIncomingRequest(any())
    }

    private fun createViewModel() = ChatFeedViewModel(
        savedStateHandle = SavedStateHandle(
            mapOf(ChatFeedPayload::class.java.name to ChatFeedPayload.existingContactChat(contactAccountId))
        ),
        router = router,
        interactor = interactor,
        messageUiMapper = mock(ChatMessageUiMapper::class.java),
        clipboardService = mock(ClipboardService::class.java),
        menuActionsProvider = mock(ChatMenuActionsProvider::class.java),
        permissionAsker = permissionAsker,
        attachmentExecutor = mock(AttachmentExecutor::class.java),
        dispatchers = TestCoroutineDispatchers(Dispatchers.Unconfined),
        voiceRecordingController = VoiceRecordingController(voiceRecorder),
        dictationController = DictationController(transcripts),
        fileProvider = fileProvider,
        draftControllerFactory = draftControllerFactory,
        callStateTracker = mockWithIdleFlows()
    )

    private inline fun <reified T> mockWithIdleFlows(): T = mock(
        T::class.java,
        withSettings().defaultAnswer { invocation ->
            if (Flow::class.java.isAssignableFrom(invocation.method.returnType)) emptyFlow<Any>() else RETURNS_DEFAULTS.answer(invocation)
        }
    )
}
