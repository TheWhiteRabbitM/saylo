package io.paritytech.polkadotapp.feature_chats_impl.domain.pinned

import android.os.SystemClock
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.paritytech.polkadotapp.common.domain.privacy.SayLoPrivacy
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatId
import io.paritytech.polkadotapp.feature_chats_api.domain.model.privacyKey
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.contextWithPreferences
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SayLoPinnedChatsTest {
    init {
        mockkStatic(SystemClock::class)
        every { SystemClock.elapsedRealtime() } returns 0
    }

    private val context = contextWithPreferences()
    private val privacy = SayLoPrivacy(context)
    private val pinned = SayLoPinnedChats(context, privacy)

    @After
    fun tearDown() = unmockkStatic(SystemClock::class)

    @Test
    fun `five chats can be pinned and the sixth is refused`() {
        (1..5).forEach { assertTrue(pinned.pin(chat(it))) }

        assertFalse(pinned.canPinMore())
        assertFalse(pinned.pin(chat(6)))
        assertFalse(pinned.isPinned(chat(6)))

        pinned.unpin(chat(3))
        assertTrue(pinned.pin(chat(6)))
    }

    @Test
    fun `pinning again changes nothing, even when there is no more room`() {
        (1..5).forEach { pinned.pin(chat(it)) }

        assertTrue(pinned.pin(chat(1)))
        assertEquals(5, pinned.observe().value.size)
    }

    @Test
    fun `pins survive a restart`() {
        pinned.pin(chat(1))
        pinned.pin(chat(2))

        assertEquals(keys(2, 1), SayLoPinnedChats(context, privacy).observe().value)
    }

    @Test
    fun `hidden chats do not take up room`() {
        (1..5).forEach { pinned.pin(chat(it)) }
        privacy.setHidden(chat(1).privacyKey(), hidden = true)

        assertTrue(pinned.pin(chat(6)))
    }

    @Test
    fun `pinned chats come first and the others keep their order`() {
        val chats = listOf("a", "b", "c", "d", "e")

        assertEquals(listOf("d", "b", "a", "c", "e"), chats.pinnedFirst(listOf("d", "gone", "b")) { it })
        assertEquals(chats, chats.pinnedFirst(emptyList()) { it })
    }

    private fun chat(number: Int) = ChatId.fromRawValue(byteArrayOf(number.toByte()))

    private fun keys(vararg numbers: Int) = numbers.map { chat(it).privacyKey() }
}
