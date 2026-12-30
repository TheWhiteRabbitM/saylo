package io.paritytech.polkadotapp.feature_chats_impl.domain.backup

import android.os.SystemClock
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import io.novasama.substrate_sdk_android.koltinx_serialization_scale.binary.BinaryScale
import io.novasama.substrate_sdk_android.koltinx_serialization_scale.binary.decodeFromByteArray
import io.paritytech.polkadotapp.common.domain.model.intoAccountId
import io.paritytech.polkadotapp.common.domain.privacy.SayLoPrivacy
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatId
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessage
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageId
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageOrigin
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageReaction
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageReactionContent
import io.paritytech.polkadotapp.feature_chats_api.domain.model.MessageRevision
import io.paritytech.polkadotapp.feature_chats_api.domain.model.privacyKey
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ChatMessageRepository
import io.paritytech.polkadotapp.feature_chats_impl.domain.ChatEngine
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.SayLoGroup
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.SayLoGroupPolls
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.SayLoGroupStore
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.SayLoGroupsExtension
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.contextWithPreferences
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.invite.SayLoGroupInvites
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.invite.SayLoJoinRequest
import io.paritytech.polkadotapp.feature_chats_impl.domain.lifecycle.SayLoMessageLifecycle
import io.paritytech.polkadotapp.feature_chats_impl.domain.pinned.SayLoPinnedChats
import io.paritytech.polkadotapp.feature_chats_impl.domain.profile.SayLoNicknameStore
import io.paritytech.polkadotapp.feature_chats_impl.domain.scheduled.SayLoScheduledMessages
import io.paritytech.polkadotapp.feature_chats_impl.domain.scheduled.ScheduledMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val GROUP_ID = "00000000000000000000000000000000"

class RealChatBackupContentUseCaseTest {
    init {
        mockkStatic(SystemClock::class)
        every { SystemClock.elapsedRealtime() } returns 0
    }

    private val bruno = ByteArray(32) { 2 }.intoAccountId()
    private val chatId = SayLoGroupsExtension.chatIdFor(GROUP_ID)
    private val contactChat = ChatId.fromContact(bruno)

    private val oldPhone = Phone()
    private val newPhone = Phone()

    @After
    fun tearDown() = unmockkStatic(SystemClock::class)

    @Test
    fun `a restored group keeps its description, revision, link and requests`() = runBlocking<Unit> {
        oldPhone.groups.put(group(revision = 7).copy(description = "Our trip"))
        val token = oldPhone.invites.createToken(GROUP_ID)
        oldPhone.invites.addRequest(SayLoJoinRequest(GROUP_ID, "carla"))

        restore()

        val restored = newPhone.groups.get(GROUP_ID)!!
        assertEquals("Our trip", restored.description)
        assertEquals(7L, restored.revision)
        assertEquals(token, newPhone.invites.tokenOf(GROUP_ID))
        assertEquals(listOf(SayLoJoinRequest(GROUP_ID, "carla")), newPhone.invites.observe().value.requests)
    }

    @Test
    fun `a group the phone already has keeps its own details`() = runBlocking<Unit> {
        oldPhone.groups.put(group(revision = 7).copy(description = "Our trip"))
        oldPhone.invites.createToken(GROUP_ID)
        newPhone.groups.put(group(revision = 9))

        restore()

        assertNull(newPhone.groups.get(GROUP_ID)!!.description)
        assertEquals(9L, newPhone.groups.get(GROUP_ID)!!.revision)
        assertNull(newPhone.invites.tokenOf(GROUP_ID))
    }

    @Test
    fun `captions and reactions come back, photos without words do not`() = runBlocking<Unit> {
        oldPhone.groups.put(group(revision = 7))
        oldPhone.write("text", ChatMessage.Content.Text("bruno\nhello"))
        oldPhone.write("photo", ChatMessage.Content.RichText("bruno\nthe beach", emptyList()))
        oldPhone.write("silent", ChatMessage.Content.RichText("bruno\n", emptyList()))
        oldPhone.reactions += reaction("photo", ChatMessageOrigin.User)
        oldPhone.reactions += reaction("photo", ChatMessageOrigin.Contact(bruno))
        oldPhone.reactions += reaction("silent", ChatMessageOrigin.User)

        restore()

        assertEquals(setOf("text", "photo"), newPhone.messages.keys)
        assertEquals("bruno\nthe beach", (newPhone.messages.getValue("photo").content as ChatMessage.Content.RichText).text)
        assertEquals(
            listOf("photo" to null, "photo" to bruno),
            newPhone.reactions.map { it.messageId to (it.origin as? ChatMessageOrigin.Contact)?.contactAccountId },
        )
    }

    @Test
    fun `an edited message is saved as it was last read`() = runBlocking<Unit> {
        oldPhone.groups.put(group(revision = 7))
        oldPhone.write("text", ChatMessage.Content.Text("bruno\nhelo"))
        oldPhone.revisions["text"] = MessageRevision("text", ChatMessage.Content.Text("bruno\nhello"), chatId, timestamp = 2)

        restore()

        assertEquals("bruno\nhello", (newPhone.messages.getValue("text").content as ChatMessage.Content.Text).text)
    }

    @Test
    fun `pinned chats keep their order`() = runBlocking<Unit> {
        oldPhone.pinned.pin(contactChat)
        oldPhone.pinned.pin(chatId)

        restore()

        assertEquals(listOf(chatId.privacyKey(), contactChat.privacyKey()), newPhone.pinned.observe().value)
    }

    @Test
    fun `scheduled messages come back unless their time has passed`() = runBlocking<Unit> {
        val tomorrow = System.currentTimeMillis() + 24 * 60 * 60 * 1000
        oldPhone.scheduledMessages += ScheduledMessage("1", "02", "tomorrow", tomorrow, "answered")
        oldPhone.scheduledMessages += ScheduledMessage("2", "02", "yesterday", sendAt = 1)

        restore()

        verify(exactly = 1) { newPhone.scheduled.schedule(any(), any(), any(), any()) }
        verify(exactly = 1) { newPhone.scheduled.schedule(any(), "tomorrow", tomorrow, "answered") }
    }

    @Test
    fun `hidden chats are left out unless asked for`() = runBlocking<Unit> {
        oldPhone.privacy.setHidden(contactChat.privacyKey(), hidden = true)
        oldPhone.pinned.pin(contactChat)
        oldPhone.scheduledMessages += ScheduledMessage("1", "02", "tomorrow", Long.MAX_VALUE, null)

        val extras = oldPhone.export().last() as ChatBackupLocalState.ChatExtras

        assertTrue(extras.pinnedChats.isEmpty())
        assertTrue(extras.scheduledMessages.isEmpty())
    }

    private suspend fun restore() {
        oldPhone.backup.exportLocalState(includeHidden = false).toList().forEach { newPhone.backup.importLocalState(it) }
    }

    private fun group(revision: Long) =
        SayLoGroup.new(GROUP_ID, "Group", null, listOf("anna", "bruno"), emptySet(), owner = "anna", revision = revision)

    private fun reaction(messageId: String, origin: ChatMessageOrigin) =
        ChatMessageReaction(messageId, ChatMessageReactionContent("x"), origin, timestamp = 1)

    private inner class Phone {
        val messages = linkedMapOf<ChatMessageId, ChatMessage>()
        val revisions = mutableMapOf<ChatMessageId, MessageRevision>()
        val reactions = mutableListOf<ChatMessageReaction>()
        val scheduledMessages = mutableListOf<ScheduledMessage>()
        private val context = contextWithPreferences()
        val privacy = SayLoPrivacy(context)
        val groups = SayLoGroupStore(context)
        val invites = SayLoGroupInvites(context)
        val pinned = SayLoPinnedChats(context, privacy)
        val scheduled: SayLoScheduledMessages = mockk(relaxed = true) {
            every { due(any()) } answers { scheduledMessages }
            every { of(any()) } returns emptyList()
            every { chatIdOf(any()) } returns contactChat
        }

        private val nicknames: SayLoNicknameStore = mockk(relaxed = true) {
            every { observeMyNickname() } returns flowOf(null)
            every { observeContactNicknames() } returns MutableStateFlow(emptyMap())
        }
        private val lifecycle: SayLoMessageLifecycle = mockk(relaxed = true) {
            every { observeTimers() } returns MutableStateFlow(emptyMap())
            every { isTransient(any()) } returns false
        }
        private val chatMessageRepository: ChatMessageRepository = mockk(relaxed = true) {
            coEvery { getMessages(any(), any()) } answers { messages.values.toList() }
            coEvery { getMessageStatuses(any()) } answers {
                firstArg<List<ChatMessageId>>().filter { it in messages }.associateWith { ChatMessage.Status.NEW }
            }
            every { subscribeReactions(any()) } answers { flowOf(reactions.toList()) }
            coEvery { addReaction(any(), any()) } answers { reactions += firstArg<ChatMessageReaction>() }
        }
        private val chatEngine: ChatEngine = mockk(relaxed = true) {
            every { subscribeRevisions(any()) } answers { flowOf(revisions.toMap()) }
            coEvery { saveMessage(any(), any(), any(), any(), any()) } answers {
                val message = firstArg<ChatMessage>()
                messages.putIfAbsent(message.id, message) == null
            }
        }

        val backup = RealChatBackupContentUseCase(
            messages = mockk(),
            chatMessageRepository = chatMessageRepository,
            chatRoomRepository = mockk(relaxed = true),
            chatEngine = chatEngine,
            lifecycle = lifecycle,
            nicknames = nicknames,
            groups = groups,
            polls = SayLoGroupPolls(context),
            privacy = privacy,
            invites = invites,
            pinnedChats = pinned,
            scheduledMessages = scheduled,
        )

        fun write(id: String, content: ChatMessage.Content) {
            messages[id] = ChatMessage.new(messageId = id, chatId = chatId, content = content, origin = ChatMessageOrigin.Contact(bruno))
        }

        suspend fun export(): List<ChatBackupLocalState> =
            backup.exportLocalState(includeHidden = false).toList().map { BinaryScale.decodeFromByteArray<ChatBackupLocalState>(it) }
    }
}
