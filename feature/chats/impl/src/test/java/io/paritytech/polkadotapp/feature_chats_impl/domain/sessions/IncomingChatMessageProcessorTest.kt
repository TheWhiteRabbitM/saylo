package io.paritytech.polkadotapp.feature_chats_impl.domain.sessions

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.paritytech.polkadotapp.common.domain.model.intoAccountId
import io.paritytech.polkadotapp.feature_calls_api.domain.CallController
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatId
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessage
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageId
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageOrigin
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageReactionContent
import io.paritytech.polkadotapp.feature_chats_api.domain.model.Contact
import io.paritytech.polkadotapp.feature_chats_impl.data.model.toEncodedMessage
import io.paritytech.polkadotapp.feature_chats_impl.data.notifications.ChatPushNotificationHandler
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ChatMessageRepository
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ContactsRepository
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.FileDownloadRepository
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ProcessedChatMessageRepository
import io.paritytech.polkadotapp.feature_chats_impl.domain.ChatEngine
import io.paritytech.polkadotapp.feature_chats_impl.domain.ChatMessagePlacement
import io.paritytech.polkadotapp.feature_chats_impl.domain.lifecycle.SayLoMessageLifecycle
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class IncomingChatMessageProcessorTest {
    private val peer = ByteArray(32) { 1 }.intoAccountId()
    private val chatId = ChatId.fromContact(peer)

    private val stored = linkedMapOf<ChatMessageId, ChatMessage>()
    private val processed = FakeProcessedMessages()
    private val notified = mutableListOf<ChatMessageId>()
    private val unsavable = mutableSetOf<ChatMessageId>()

    private val chatEngine: ChatEngine = mockk(relaxed = true)
    private val chatMessageRepository: ChatMessageRepository = mockk(relaxed = true)
    private val contactsRepository: ContactsRepository = mockk(relaxed = true)
    private val callController: CallController = mockk(relaxed = true)
    private val fileDownloadRepository: FileDownloadRepository = mockk(relaxed = true)
    private val lifecycle: SayLoMessageLifecycle = mockk(relaxed = true)
    private val notifier: ChatPushNotificationHandler = mockk(relaxed = true)

    private val processor = IncomingChatMessageProcessor(
        chatEngine = chatEngine,
        processedChatMessageRepository = processed,
        contactsRepository = contactsRepository,
        chatMessageRepository = chatMessageRepository,
        callController = callController,
        fileDownloadRepository = fileDownloadRepository,
        fileDownloadStarter = mockk(relaxed = true),
        compactionExpansionStarter = mockk(relaxed = true),
        fallbackUsernameGenerator = mockk(relaxed = true),
        chatSigners = mockk(relaxed = true),
        transientMessageProcessor = mockk(relaxed = true),
        groupService = mockk(relaxed = true),
        nicknameStore = mockk(relaxed = true),
        peerStore = mockk(relaxed = true),
        photoStore = mockk(relaxed = true),
        messageLifecycle = lifecycle,
        messageDeletion = mockk(relaxed = true),
        incomingNotifier = { notifier },
    )

    @Before
    fun setUp() {
        val contact = mockk<Contact>(relaxed = true) {
            every { accountId } returns peer
            every { username } returns "peer"
        }
        coEvery { contactsRepository.getContact(any()) } returns contact
        coEvery { chatMessageRepository.getMessageById(any(), any(), any()) } returns null
        coEvery { chatMessageRepository.getMessageStatuses(any()) } answers {
            firstArg<List<ChatMessageId>>().filter { it in stored }.associateWith { ChatMessage.Status.NEW }
        }
        coEvery { chatEngine.saveMessages(any(), any(), any()) } answers {
            val messages = firstArg<List<ChatMessage>>()
            check(messages.none { it.id in unsavable }) { "Not saved" }
            messages.filter { stored.putIfAbsent(it.id, it) == null }
        }
        coEvery { notifier.notifyReceivedInSession(any(), any()) } answers { notified += secondArg<List<ChatMessage>>().map { it.id } }
        every { lifecycle.isTombstoned(any()) } returns false
    }

    @Test
    fun `a message is marked processed only once it was handled`() = runBlocking<Unit> {
        coEvery { contactsRepository.setPeerLeft(any(), any()) } throws IllegalStateException("Busy")

        val result = runCatching { receive(message("joined", ChatMessage.Content.ContactAdded)) }

        assertTrue(result.isFailure)
        assertFalse("joined" in processed.processed)
    }

    @Test
    fun `a message that failed is handled when it is delivered again`() = runBlocking<Unit> {
        val message = message("joined", ChatMessage.Content.ContactAdded)
        coEvery { contactsRepository.setPeerLeft(any(), any()) } throws IllegalStateException("Busy") andThen Unit
        runCatching { receive(message) }

        receive(message)

        assertTrue("joined" in processed.processed)
        assertEquals(listOf("joined"), notified)
    }

    @Test
    fun `a message that keeps failing is given up on`() = runBlocking<Unit> {
        val message = message("joined", ChatMessage.Content.ContactAdded)
        coEvery { contactsRepository.setPeerLeft(any(), any()) } throws IllegalStateException("Broken")
        repeat(2) { assertTrue(runCatching { receive(message) }.isFailure) }

        receive(message)

        assertTrue("joined" in processed.processed)
    }

    @Test
    fun `a message that cannot be stored does not hold back the others`() = runBlocking<Unit> {
        unsavable += "odd"

        val result = runCatching { receive(message("odd", text("odd")), message("fine", text("fine"))) }

        assertTrue(result.isFailure)
        assertEquals(setOf("fine"), stored.keys)
        assertEquals(listOf("fine"), notified)
    }

    @Test
    fun `what cannot be read is not asked for again`() = runBlocking<Unit> {
        processor.processRaw(peer, listOf(byteArrayOf(1, 2, 3)), ChatMessagePlacement.ByTimestamp)

        assertTrue(stored.isEmpty())
    }

    @Test
    fun `a message delivered twice is notified and handled once`() = runBlocking<Unit> {
        val message = message("joined", ChatMessage.Content.ContactAdded)

        repeat(2) { receive(message) }

        coVerify(exactly = 1) { contactsRepository.setPeerLeft(any(), any()) }
        assertEquals(listOf("joined"), notified)
    }

    @Test
    fun `a message deleted here does not come back`() = runBlocking<Unit> {
        val message = message("old", text("old"))
        receive(message)
        delete("old")

        receive(message)

        assertTrue(stored.isEmpty())
        assertEquals(listOf("old"), notified)
    }

    @Test
    fun `what opens a chat is stored again after the chat was deleted`() = runBlocking<Unit> {
        val message = message("accepted", ChatMessage.Content.ChatAccepted("request"))
        receive(message)
        delete("accepted")

        receive(message)

        assertEquals(setOf("accepted"), stored.keys)
    }

    @Test
    fun `a call rings once`() = runBlocking<Unit> {
        val offer = message("call", ChatMessage.Content.DataChannelOffer(byteArrayOf(1), ChatMessage.Content.DataChannelOffer.Purpose.AUDIO_CALL))

        repeat(2) { receive(offer) }

        coVerify(exactly = 1) { callController.initiateIncomingCall(any(), any(), any(), any()) }
    }

    @Test
    fun `a reaction to a message we don't have is done with`() = runBlocking<Unit> {
        receive(message("reaction", ChatMessage.Content.Reacted("missing", ChatMessageReactionContent("x"))))

        coVerify(exactly = 0) { chatMessageRepository.addReaction(any(), any()) }
        assertTrue("reaction" in processed.processed)
    }

    private suspend fun receive(vararg messages: ChatMessage) =
        processor.processRaw(peer, messages.map { it.toEncodedMessage().getOrThrow() }, ChatMessagePlacement.ByTimestamp)

    /** Deleting a message also forgets that it was processed. */
    private fun delete(id: ChatMessageId) {
        stored.remove(id)
        processed.processed.remove(id)
    }

    private fun text(value: String) = ChatMessage.Content.Text(value)

    private fun message(id: ChatMessageId, content: ChatMessage.Content) =
        ChatMessage.new(messageId = id, chatId = chatId, content = content, origin = ChatMessageOrigin.Contact(peer))

    private class FakeProcessedMessages : ProcessedChatMessageRepository {
        val processed = mutableSetOf<ChatMessageId>()
        private val received = mutableSetOf<ChatMessageId>()

        override suspend fun tryMarkProcessed(messageIds: List<ChatMessageId>) = messageIds.filter { processed.add(it) }.toSet()

        override suspend fun tryMarkProcessed(messageId: ChatMessageId) = processed.add(messageId)

        override suspend fun getProcessed(messageIds: List<ChatMessageId>) = messageIds.filter { it in processed }.toSet()

        override suspend fun markReceived(messageIds: List<ChatMessageId>) {
            received += messageIds
        }

        override suspend fun getReceived(messageIds: List<ChatMessageId>) = messageIds.filter { it in received }.toSet()
    }
}
