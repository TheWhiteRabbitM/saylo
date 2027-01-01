package io.paritytech.polkadotapp.feature_chats_impl.domain.telegram

import io.paritytech.polkadotapp.feature_chats_impl.data.telegram.TelegramApiException
import io.paritytech.polkadotapp.feature_chats_impl.data.telegram.TelegramBotApi
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val TOKEN = "12345:secret"

class TelegramBotApiTest {
    private val telegram = FakeTelegram()
    private val api = TelegramBotApi(telegram.url)

    @After
    fun tearDown() = telegram.close()

    @Test
    fun `an update that cannot be read does not hide the others`() = runBlocking<Unit> {
        telegram.answer = {
            200 to """{"ok":true,"result":[
                {"update_id":7,"business_message":{"surprise":1}},
                {"update_id":8,"business_message":{"message_id":3,"chat":{"id":5,"type":"private"},"text":"hi","new_field":{}}}
            ]}"""
        }

        val updates = api.getUpdates(TOKEN, offset = 7, wait = Duration.ZERO).getOrThrow()

        assertEquals(listOf(7L, 8L), updates.map { it.id })
        assertNull(updates[0].content)
        assertEquals("hi", updates[1].content?.message?.text)
    }

    @Test
    fun `a refusal carries its code and how long to wait`() = runBlocking<Unit> {
        telegram.answer = { 429 to """{"ok":false,"error_code":429,"description":"slow","parameters":{"retry_after":4}}""" }

        val error = api.getMe(TOKEN).exceptionOrNull() as TelegramApiException.Refused

        assertEquals(429, error.code)
        assertEquals(4.seconds, error.retryAfter)
    }

    @Test
    fun `a message without an answer is asked for only once and its fate is unknown`() = runBlocking<Unit> {
        telegram.answer = { null }

        val error = send().exceptionOrNull()

        assertTrue(error is TelegramApiException.NoAnswer)
        assertEquals(1, telegram.requests.size)
    }

    @Test
    fun `a broken server answer leaves the fate of a message unknown`() = runBlocking<Unit> {
        telegram.answer = { 502 to "<html>" }

        assertTrue(send().exceptionOrNull() is TelegramApiException.NoAnswer)
    }

    @Test
    fun `nothing is sent when Telegram cannot be reached, and the error does not tell the token`() = runBlocking<Unit> {
        telegram.close()

        val error = send().exceptionOrNull()

        assertTrue(error is TelegramApiException.NotSent)
        assertNotNull(error)
        assertFalse(error!!.stackTraceToString().contains("secret"))
    }

    private suspend fun send() = api.sendMessage(TOKEN, connectionId = "c", chatId = 5, text = "hi", replyTo = null)
}
