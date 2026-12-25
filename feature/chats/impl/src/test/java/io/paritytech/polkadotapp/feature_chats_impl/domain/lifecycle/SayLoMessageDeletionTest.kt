package io.paritytech.polkadotapp.feature_chats_impl.domain.lifecycle

import android.content.Context
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.slot
import io.mockk.unmockkObject
import io.mockk.verify
import io.paritytech.polkadotapp.common.domain.model.intoAccountId
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatId
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessage
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageOrigin
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ChatMessageRepository
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.FileDownloadRepository
import io.paritytech.polkadotapp.feature_chats_impl.domain.ChatEngine
import io.paritytech.polkadotapp.feature_chats_impl.domain.profile.SayLoMessageMeta
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Test

private const val MESSAGE_ID = "message"
private const val REPLACEMENT = "Message deleted"
private const val HIDDEN_MARK = "#deleted"

class SayLoMessageDeletionTest {
    private val peer = ByteArray(32) { 1 }.intoAccountId()
    private val stranger = ByteArray(32) { 2 }.intoAccountId()
    private val chatId = ChatId.fromContact(peer)

    private val context: Context = mockk { every { getString(any()) } returns REPLACEMENT }
    private val chatEngine: ChatEngine = mockk(relaxed = true)
    private val repository: ChatMessageRepository = mockk(relaxed = true)
    private val downloads: FileDownloadRepository = mockk(relaxed = true)
    private val lifecycle: SayLoMessageLifecycle = mockk(relaxed = true)

    private val deletion = SayLoMessageDeletion(context, { chatEngine }, repository, downloads, lifecycle)

    // The real mark is written with org.json, which is only a stub in JVM tests.
    @Before
    fun setUp() {
        mockkObject(SayLoMessageMeta)
        every { SayLoMessageMeta.append(any(), mapOf(SayLoMessageMeta.DELETED to "1")) } answers { firstArg<String>() + HIDDEN_MARK }
        every { SayLoMessageMeta.extract(any()) } answers {
            if (firstArg<String>().endsWith(HIDDEN_MARK)) mapOf(SayLoMessageMeta.DELETED to "1") else null
        }
    }

    @After
    fun tearDown() = unmockkObject(SayLoMessageMeta)

    @Test
    fun `deleting for everyone sends a readable replacement and then removes the message`() = runTest {
        val message = stored(ChatMessageOrigin.User)
        val sent = slot<ChatMessage.Content>()

        assertTrue(deletion.deleteForEveryone(chatId, MESSAGE_ID).isSuccess)

        coVerifyOrder {
            chatEngine.sendUserMessage(any(), chatId, capture(sent), any(), any())
            lifecycle.deleteNow(listOf(message))
        }
        val edited = sent.captured as ChatMessage.Content.Edited
        assertEquals(MESSAGE_ID, edited.messageId)
        assertEquals(REPLACEMENT + HIDDEN_MARK, edited.content.text)
        assertTrue(edited.content.attachments.isEmpty())
    }

    @Test
    fun `a message of the other person cannot be deleted for everyone`() = runTest {
        stored(ChatMessageOrigin.Contact(peer))

        assertTrue(deletion.deleteForEveryone(chatId, MESSAGE_ID).isFailure)

        coVerify(exactly = 0) { chatEngine.sendUserMessage(any(), any(), any(), any(), any()) }
        coVerify(exactly = 0) { lifecycle.deleteNow(any()) }
    }

    @Test
    fun `the author can delete their message on our phone, with its earlier edits`() = runTest {
        val message = stored(ChatMessageOrigin.Contact(peer))
        val edit = message(ChatMessageOrigin.Contact(peer), "edit", edited("new text"))
        coEvery { repository.getMessages(chatId, any()) } returns listOf(message, edit)

        assertTrue(deletion.onEditReceived(chatId, deletionMark(), ChatMessageOrigin.Contact(peer)))

        coVerify { lifecycle.deleteNow(listOf(edit, message)) }
    }

    @Test
    fun `nobody can delete a message written by someone else`() = runTest {
        stored(ChatMessageOrigin.User)
        deletion.onDeletionReceived(chatId, MESSAGE_ID, ChatMessageOrigin.Contact(peer))

        stored(ChatMessageOrigin.Contact(peer))
        deletion.onDeletionReceived(chatId, MESSAGE_ID, ChatMessageOrigin.Contact(stranger))

        coVerify(exactly = 0) { lifecycle.deleteNow(any()) }
    }

    @Test
    fun `a deletion that overtakes its message is remembered`() = runTest {
        coEvery { chatEngine.findMessage(chatId, MESSAGE_ID) } returns null
        val author = ChatMessageOrigin.Contact(peer)

        deletion.onDeletionReceived(chatId, MESSAGE_ID, author)

        verify { lifecycle.awaitDeletion(chatId, MESSAGE_ID, author) }
    }

    @Test
    fun `an ordinary edit is not a deletion`() = runTest {
        stored(ChatMessageOrigin.Contact(peer))

        assertFalse(deletion.onEditReceived(chatId, edited(REPLACEMENT), ChatMessageOrigin.Contact(peer)))

        coVerify(exactly = 0) { lifecycle.deleteNow(any()) }
    }

    private fun stored(origin: ChatMessageOrigin): ChatMessage {
        val message = message(origin, MESSAGE_ID, ChatMessage.Content.Text("hello"))
        coEvery { chatEngine.findMessage(chatId, MESSAGE_ID) } returns message
        coEvery { repository.getMessages(chatId, any()) } returns listOf(message)
        return message
    }

    private fun message(origin: ChatMessageOrigin, id: String, content: ChatMessage.Content) =
        ChatMessage.new(messageId = id, chatId = chatId, content = content, origin = origin)

    private fun edited(text: String) = ChatMessage.Content.Edited(MESSAGE_ID, ChatMessage.Content.RichText(text, emptyList()))

    private fun deletionMark() = edited(REPLACEMENT + HIDDEN_MARK)
}
