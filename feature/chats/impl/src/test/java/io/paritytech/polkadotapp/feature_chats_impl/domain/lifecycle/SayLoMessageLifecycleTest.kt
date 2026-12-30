package io.paritytech.polkadotapp.feature_chats_impl.domain.lifecycle

import android.net.Uri
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.paritytech.polkadotapp.common.data.storage.file.FileProvider
import io.paritytech.polkadotapp.common.domain.model.intoAccountId
import io.paritytech.polkadotapp.feature_chats_api.domain.model.Attachment
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatId
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessage
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageOrigin
import io.paritytech.polkadotapp.feature_chats_api.domain.model.privacyKey
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ChatMessageRepository
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.FileDownloadRepository
import io.paritytech.polkadotapp.feature_chats_impl.data.storage.downloadPrefixOf
import io.paritytech.polkadotapp.feature_chats_impl.data.storage.oldDownloadPrefixOf
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.contextWithPreferences
import io.paritytech.polkadotapp.feature_chats_impl.domain.profile.SayLoMessageMeta
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SayLoMessageLifecycleTest {
    @get:Rule
    val downloads = TemporaryFolder()

    private val peer = ByteArray(32) { 1 }.intoAccountId()
    private val chatId = ChatId.fromContact(peer)

    private val context = contextWithPreferences()
    private val repository: ChatMessageRepository = mockk(relaxed = true)
    private val fileDownloads: FileDownloadRepository = mockk(relaxed = true)
    private val fileProvider: FileProvider = mockk()

    @Before
    fun setUp() {
        every { fileProvider.getFileInScopedStorage(any()) } returns downloads.root
        coEvery { fileDownloads.getFilePath(any()) } returns null
        coEvery { repository.getRichTextMessages() } returns emptyList()
    }

    @Test
    fun `ids that differ only in special characters have different files`() {
        assertEquals(oldDownloadPrefixOf("a:b"), oldDownloadPrefixOf("a/b"))
        assertNotEquals(downloadPrefixOf("a:b"), downloadPrefixOf("a/b"))
    }

    @Test
    fun `a deleted message takes its files along and leaves those of the others`() = runBlocking<Unit> {
        val own = downloads.newFile(downloadPrefixOf("a:b") + "photo.jpg")
        val other = downloads.newFile(downloadPrefixOf("a/b") + "photo.jpg")

        lifecycle().deleteNow(listOf(stored("a:b", file = own)))

        assertFalse(own.exists())
        assertTrue(other.exists())
    }

    @Test
    fun `files with an old name are deleted with their own message only`() = runBlocking<Unit> {
        val own = downloads.newFile(oldDownloadPrefixOf("a:b") + "01.jpg")
        val other = downloads.newFile(oldDownloadPrefixOf("a/b") + "02.jpg")

        lifecycle().deleteNow(listOf(stored("a:b", file = own)))

        assertFalse(own.exists())
        assertTrue(other.exists())
    }

    @Test
    fun `an old file that another message still shows is kept`() = runBlocking<Unit> {
        val shared = downloads.newFile(oldDownloadPrefixOf("a:b") + "01.jpg")
        val other = stored("a/b", file = shared)
        coEvery { repository.getRichTextMessages() } returns listOf(other)

        lifecycle().deleteNow(listOf(stored("a:b", file = shared)))

        assertTrue(shared.exists())
    }

    @Test
    fun `tracking a message again gives it no more time`() {
        val lifecycle = lifecycle()
        val message = message("vanishing", ChatMessage.Content.Text("hello"))
        val meta = mapOf(SayLoMessageMeta.EXPIRES_IN_SECONDS to "3600")
        lifecycle.track(message, meta, incoming = true)
        val expiresAt = lifecycle.observeMarks().value.getValue("vanishing").expiresAt
        lifecycle.setTimerByUser(chatId, 0)
        Thread.sleep(5)

        lifecycle.track(message, meta, incoming = true)

        assertEquals(expiresAt, lifecycle.observeMarks().value.getValue("vanishing").expiresAt)
        assertEquals(0, lifecycle.timerOf(chatId))
    }

    @Test
    fun `awaited deletions stored by an earlier version still count`() {
        val key = "${chatId.privacyKey()}/late/$peer"
        context.getSharedPreferences("saylo_messages", 0).edit().putString("tombstones", "gone,$key").apply()

        val lifecycle = lifecycle()

        assertTrue(lifecycle.isTombstoned(message("gone", ChatMessage.Content.Text("hello"))))
        assertTrue(lifecycle.isTombstoned(message("late", ChatMessage.Content.Text("hello"))))
        assertFalse(lifecycle.isTombstoned(message("other", ChatMessage.Content.Text("hello"))))
    }

    private fun lifecycle() = SayLoMessageLifecycle(context, repository, fileProvider, fileDownloads)

    private fun stored(id: String, file: File): ChatMessage {
        val attachment = mockk<Attachment.Hosted> { every { uri } returns uriOf(file) }
        val message = message(id, ChatMessage.Content.RichText(null, listOf(attachment)))
        every { repository.subscribeMessageById(id, any()) } returns flowOf(message)
        return message
    }

    private fun uriOf(file: File): Uri = mockk { every { lastPathSegment } returns file.name }

    private fun message(id: String, content: ChatMessage.Content) =
        ChatMessage.new(messageId = id, chatId = chatId, content = content, origin = ChatMessageOrigin.Contact(peer))
}
