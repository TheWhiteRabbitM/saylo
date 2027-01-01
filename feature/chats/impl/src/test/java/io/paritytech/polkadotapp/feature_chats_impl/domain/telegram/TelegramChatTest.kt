package io.paritytech.polkadotapp.feature_chats_impl.domain.telegram

import android.content.Context
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.paritytech.polkadotapp.common.data.app.AppLifecycleState
import io.paritytech.polkadotapp.common.data.storage.preferences.encrypted.EncryptedPreferences
import io.paritytech.polkadotapp.common.presentation.AppLifecycleObserver
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessage
import io.paritytech.polkadotapp.feature_chats_api.domain.model.isUser
import io.paritytech.polkadotapp.feature_chats_api.domain.telegram.TelegramConnectError
import io.paritytech.polkadotapp.feature_chats_api.domain.telegram.TelegramConnectionState
import io.paritytech.polkadotapp.feature_chats_api.domain.telegram.TelegramConnectionStep
import io.paritytech.polkadotapp.feature_chats_api.domain.telegram.TelegramProblem
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ChatRoomRepository
import io.paritytech.polkadotapp.feature_chats_impl.data.telegram.TelegramBotApi
import io.paritytech.polkadotapp.feature_chats_impl.data.telegram.TelegramLinkStore
import io.paritytech.polkadotapp.feature_chats_impl.domain.ChatEngine
import io.paritytech.polkadotapp.feature_chats_impl.domain.lifecycle.SayLoMessageLifecycle
import io.paritytech.polkadotapp.feature_chats_impl.domain.profile.SayLoMessageMeta
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.seconds

private const val TOKEN = "1234567:AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"
private const val OWNER = 100L
private const val FRIEND = 200L
private const val BOT = 1234567L

/** The whole way between a fake Telegram and the chat, except for the database. */
class TelegramChatTest {
    private val telegram = FakeTelegram()
    private val api = TelegramBotApi(telegram.url)

    private val stored = ConcurrentHashMap<String, String>()
    private val preferences = mockk<EncryptedPreferences> {
        every { getDecryptedString(any()) } answers { stored[firstArg()] }
        every { putEncryptedString(any(), any()) } answers { stored[firstArg()] = secondArg() }
    }
    private val store = TelegramLinkStore(preferences)

    private val messages = ConcurrentHashMap<String, ChatMessage>()
    private val edits = ConcurrentHashMap<String, String>()
    private val engine = mockk<ChatEngine> {
        coEvery { saveMessage(any(), any(), any(), any(), any()) } answers { messages.putIfAbsent(firstArg<ChatMessage>().id, firstArg()) == null }
        coEvery { findMessage(any(), any()) } answers { messages[secondArg()] }
        coEvery { updateMessageStatus(any(), any()) } answers { messages.computeIfPresent(firstArg()) { _, message -> message.copy(status = secondArg()) } }
        coEvery { saveRevision(any(), any(), any(), any()) } answers { edits[firstArg()] = secondArg<ChatMessage.Content.RichText>().text.orEmpty() }
    }
    private val rooms = mockk<ChatRoomRepository>(relaxed = true)
    private val lifecycle = mockk<SayLoMessageLifecycle> {
        coEvery { deleteNow(any()) } answers { firstArg<List<ChatMessage>>().forEach { messages.remove(it.id) } }
    }
    private val context = mockk<Context> { every { getString(any()) } returns "notice" }

    private val inbox = TelegramInbox(store, api, { engine }, rooms, lifecycle, TelegramMessageTexts(context))
    private val appLifecycle = mockk<AppLifecycleObserver> { every { subscribe() } returns flowOf(AppLifecycleState.FOREGROUND) }
    private val receiver = TelegramReceiver(store, api, inbox, appLifecycle)
    private val sender = TelegramSender(store, api) { engine }
    private val connection = RealTelegramConnection(store, api, inbox, receiver, deleteRoom = mockk(relaxed = true), pinnedChats = mockk(relaxed = true))

    private var updates = emptyList<Pair<Long, String>>()
    private var connections = mapOf("c" to OWNER)

    init {
        telegram.answer = ::answer
    }

    @After
    fun tearDown() = telegram.close()

    @Test
    fun `nothing is shown before the profile and the person are confirmed`() = runBlocking<Unit> {
        connect()
        updates = listOf(1L to linked("c", OWNER), 2L to message(10, "hello"))

        receiveUntil { nextUpdateId == 3L }

        assertTrue(messages.isEmpty())
        assertTrue(store.link.value.people.isEmpty())
        assertEquals(TelegramConnectionStep.ConfirmProfile("Me"), step())

        connection.confirmProfile()

        assertTrue(messages.isEmpty())
        assertEquals("Friend", store.link.value.people.single().name)

        inbox.acceptPerson(store.link.value.people.single().roomId)

        assertEquals("hello", texts().single())
        assertFalse(messages.values.single().origin.isUser())
    }

    @Test
    fun `a stranger who links the bot is refused together with their messages`() = runBlocking<Unit> {
        connections = mapOf("c" to OWNER, "stranger" to 999L)
        connect()
        updates = listOf(1L to linked("stranger", 999), 2L to message(10, "foreign", connection = "stranger"))
        receiveUntil { nextUpdateId == 3L }

        connection.refuseProfile()
        updates = listOf(
            3L to message(11, "foreign again", connection = "stranger"),
            4L to linked("c", OWNER),
            5L to message(12, "mine"),
        )
        receiveUntil { nextUpdateId == 6L }
        connection.confirmProfile()

        assertEquals(listOf("mine"), store.link.value.people.single().held.map { it.text })
    }

    @Test
    fun `a stranger cannot take the place of the confirmed profile`() = runBlocking<Unit> {
        connections = mapOf("c" to OWNER, "stranger" to 999L)
        openChat()
        updates = listOf(20L to linked("stranger", 999), 21L to message(30, "foreign", connection = "stranger"))

        receiveUntil { nextUpdateId == 22L }

        assertEquals(OWNER, store.link.value.profile?.ownerId)
        assertNull(store.link.value.candidate)
        assertEquals(listOf("hello"), texts())
    }

    @Test
    fun `a new connection of the same profile is adopted even when its news was lost`() = runBlocking<Unit> {
        connections = mapOf("c" to OWNER, "c2" to OWNER)
        openChat()
        updates = listOf(20L to message(30, "after reconnecting", connection = "c2"))

        receiveUntil { nextUpdateId == 21L }

        assertEquals("c2", store.link.value.profile?.connectionId)
        assertTrue("after reconnecting" in texts())
    }

    @Test
    fun `an update that could not be saved is asked for again and shown once`() = runBlocking<Unit> {
        openChat()
        var failures = 1
        coEvery { engine.saveMessage(any(), any(), any(), any(), any()) } answers {
            if (failures-- > 0) error("disk full")
            messages.putIfAbsent(firstArg<ChatMessage>().id, firstArg()) == null
        }
        updates = listOf(20L to message(30, "precious"))

        receiveUntil(patience = 20) { nextUpdateId == 21L }

        assertEquals(1, texts().count { it == "precious" })
    }

    @Test
    fun `what the user writes in Telegram shows as theirs and the echo of SayLo does not show twice`() = runBlocking<Unit> {
        openChat()
        updates = listOf(
            20L to message(30, "from my phone", from = OWNER),
            21L to message(31, "echo", from = OWNER, extra = ""","sender_business_bot":{"id":$BOT,"is_bot":true,"first_name":"b"}"""),
        )

        receiveUntil { nextUpdateId == 22L }

        assertTrue(messages.values.single { it.text() == "from my phone" }.origin.isUser())
        assertFalse("echo" in texts())
    }

    @Test
    fun `hidden SayLo marks in a Telegram message are removed`() = runBlocking<Unit> {
        openChat()
        val marked = SayLoMessageMeta.append("look", mapOf(SayLoMessageMeta.DELETED to "1"))
        updates = listOf(20L to message(30, marked))

        receiveUntil { nextUpdateId == 21L }

        assertNull(SayLoMessageMeta.extract(texts().last { it != "hello" })?.takeIf { it.isNotEmpty() })
    }

    @Test
    fun `edits and deletions of the other person are followed`() = runBlocking<Unit> {
        openChat()
        updates = listOf(20L to message(10, "hello!", kind = "edited_business_message"))
        receiveUntil { nextUpdateId == 21L }
        assertEquals(listOf("hello!"), edits.values.toList())

        updates = listOf(21L to """"deleted_business_messages":{"business_connection_id":"c","chat":{"id":$FRIEND,"type":"private"},"message_ids":[10]}""")
        receiveUntil { nextUpdateId == 22L }
        assertTrue(messages.isEmpty())
    }

    @Test
    fun `Telegram's own account with its login codes is left out`() = runBlocking<Unit> {
        openChat()
        updates = listOf(20L to message(30, "login code", chat = 777000))

        receiveUntil { nextUpdateId == 21L }

        assertEquals(1, store.link.value.people.size)
    }

    @Test
    fun `a sent message is marked sent and can be answered precisely`() = runBlocking<Unit> {
        val chatId = openChat()
        val friendMessage = messages.values.single()

        sender.sendText(chatId, "hi", replyTo = friendMessage.id)
        val mine = awaitMessage("hi", ChatMessage.Status.IS_SENT)

        val request = telegram.requests.last { it.method == "sendMessage" }.body
        assertTrue(request.contains(""""business_connection_id":"c""""))
        assertTrue(request.contains(""""message_id":10"""))
        assertFalse(sender.mayHaveArrived(mine.id))

        updates = listOf(20L to message(30, "answer", extra = ""","reply_to_message":{"message_id":77}"""))
        receiveUntil { nextUpdateId == 21L }
        assertEquals(mine.id, messages.values.single { it.text() == "answer" }.replyToMessageId)
    }

    @Test
    fun `a message without an answer fails as possibly arrived and is not repeated by itself`() = runBlocking<Unit> {
        val chatId = openChat()
        telegram.answer = { if (it.method == "sendMessage") null else answer(it) }

        sender.sendText(chatId, "hi", replyTo = null)
        val failed = awaitMessage("hi", ChatMessage.Status.DELIVERY_FAILED)

        assertTrue(sender.mayHaveArrived(failed.id))
        assertEquals(1, telegram.requests.count { it.method == "sendMessage" })

        telegram.answer = ::answer
        sender.resend(chatId, failed.id)
        awaitMessage("hi", ChatMessage.Status.IS_SENT)
    }

    @Test
    fun `a refused message surely did not arrive`() = runBlocking<Unit> {
        val chatId = openChat()
        telegram.answer = { if (it.method == "sendMessage") 400 to """{"ok":false,"error_code":400}""" else answer(it) }

        sender.sendText(chatId, "hi", replyTo = null)
        val failed = awaitMessage("hi", ChatMessage.Status.DELIVERY_FAILED)

        assertFalse(sender.mayHaveArrived(failed.id))
    }

    @Test
    fun `what was being sent when the app closed is shown as failed`() = runBlocking<Unit> {
        val chatId = openChat()
        val interrupted = ChatMessage.new(chatId = chatId, content = ChatMessage.Content.Text("half"), origin = messages.values.single().origin, status = ChatMessage.Status.PROCESSING)
        messages[interrupted.id] = interrupted
        store.update { it.copy(unsure = setOf(interrupted.id)) }

        TelegramSender(TelegramLinkStore(preferences), api) { engine }.giveUpInterrupted()

        assertEquals(ChatMessage.Status.DELIVERY_FAILED, messages[interrupted.id]?.status)
    }

    @Test
    fun `writing stops a day after their last message and when the bot is gone`() = runBlocking<Unit> {
        val chatId = openChat()
        val chats = TelegramChats(store)
        assertNull(chats.observePause(chatId).first())

        store.update { link -> link.withPerson(link.people.single().copy(lastIncomingAtSeconds = now() - 24 * 3600 - 1)) }
        assertEquals(TelegramPauseReason.WAITING_FOR_THEM, chats.observePause(chatId).first()?.reason)

        connection.disconnect(deleteChats = false)
        assertEquals(TelegramPauseReason.DISCONNECTED, chats.observePause(chatId).first()?.reason)
        assertFalse(stored.values.single().contains(TOKEN))
    }

    @Test
    fun `a wrong or refused code is told apart from a missing connection`() = runBlocking<Unit> {
        assertTrue(connection.connect("hello").exceptionOrNull() is TelegramConnectError.InvalidToken)
        assertTrue(telegram.requests.isEmpty())

        telegram.answer = { 401 to """{"ok":false,"error_code":401}""" }
        assertTrue(connection.connect(TOKEN).exceptionOrNull() is TelegramConnectError.InvalidToken)

        telegram.close()
        assertTrue(connection.connect(TOKEN).exceptionOrNull() is TelegramConnectError.NoNetwork)
    }

    @Test
    fun `a bot used by another program is reported`() = runBlocking<Unit> {
        connect()
        telegram.answer = { if (it.method == "getUpdates") 409 to """{"ok":false,"error_code":409}""" else answer(it) }

        val receiving = launch { receiver.receiveWhileOpen() }
        withTimeout(5.seconds) { receiver.problem.first { it == TelegramProblem.USED_ELSEWHERE } }
        receiving.cancel()
    }

    @Test
    fun `a long text is cut between words and nothing is lost`() {
        val text = (1..2000).joinToString(" ") { "word$it" }

        val parts = splitForTelegram(text)

        assertTrue(parts.all { it.length <= 4096 })
        assertEquals(text, parts.joinToString(" "))
        assertEquals(5000, splitForTelegram("x".repeat(5000)).sumOf { it.length })
    }

    private suspend fun connect() {
        connection.connect(TOKEN).getOrThrow()
    }

    private suspend fun openChat() = run {
        connect()
        updates = listOf(1L to linked("c", OWNER), 2L to message(10, "hello"))
        receiveUntil { nextUpdateId == 3L }
        connection.confirmProfile()
        val roomId = store.link.value.people.single().roomId
        inbox.acceptPerson(roomId).getOrThrow()
        telegramChatIdFor(roomId)
    }

    private suspend fun step() = (connection.observeState().first() as TelegramConnectionState.Connected).step

    private suspend fun receiveUntil(patience: Int = 10, isDone: TelegramLink.() -> Boolean) = coroutineScope {
        val receiving = launch { receiver.receiveWhileOpen() }
        withTimeout(patience.seconds) { store.link.first { it.isDone() } }
        receiving.cancel()
    }

    private suspend fun awaitMessage(text: String, status: ChatMessage.Status): ChatMessage = withTimeout(5.seconds) {
        while (messages.values.none { it.text() == text && it.status == status }) delay(20)
        messages.values.single { it.text() == text }
    }

    private fun texts() = messages.values.map { it.text() }

    private fun ChatMessage.text() = (content as ChatMessage.Content.Text).text

    private fun now() = System.currentTimeMillis() / 1000

    private fun answer(request: FakeTelegram.Request): Pair<Int, String> = 200 to when (request.method) {
        "getMe" -> """{"ok":true,"result":{"id":$BOT,"username":"my_bot","can_connect_to_business":true}}"""
        "getUpdates" -> {
            val offset = Regex(""""offset":(\d+)""").find(request.body)!!.groupValues[1].toLong()
            val fresh = updates.filter { it.first >= offset }
            if (fresh.isEmpty()) Thread.sleep(50)
            """{"ok":true,"result":[${fresh.joinToString(",") { (id, content) -> """{"update_id":$id,$content}""" }}]}"""
        }
        "getBusinessConnection" -> {
            val id = connections.keys.first { request.body.contains(""""$it"""") }
            """{"ok":true,"result":${connectionJson(id, connections.getValue(id))}}"""
        }
        else -> """{"ok":true,"result":{"message_id":77,"chat":{"id":$FRIEND,"type":"private"}}}"""
    }

    private fun connectionJson(id: String, owner: Long) =
        """{"id":"$id","user":{"id":$owner,"first_name":"Me"},"is_enabled":true,"rights":{"can_reply":true}}"""

    private fun linked(id: String, owner: Long) = """"business_connection":${connectionJson(id, owner)}"""

    private fun message(
        id: Long,
        text: String,
        connection: String = "c",
        from: Long = FRIEND,
        chat: Long = FRIEND,
        kind: String = "business_message",
        extra: String = "",
    ) = """"$kind":{"message_id":$id,"business_connection_id":"$connection","date":${now()},"from":{"id":$from,"first_name":"x"},""" +
        """"chat":{"id":$chat,"type":"private","first_name":"Friend","username":"friend"},"text":"$text"$extra}"""
}
