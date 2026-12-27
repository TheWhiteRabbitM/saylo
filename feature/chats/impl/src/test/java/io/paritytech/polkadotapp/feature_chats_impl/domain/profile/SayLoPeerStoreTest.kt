package io.paritytech.polkadotapp.feature_chats_impl.domain.profile

import io.mockk.every
import io.mockk.mockk
import io.paritytech.polkadotapp.common.domain.model.AccountId
import io.paritytech.polkadotapp.common.domain.model.toDataByteArray
import io.paritytech.polkadotapp.common.domain.privacy.SayLoPrivacy
import io.paritytech.polkadotapp.common.domain.privacy.SayLoPrivacySettings
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.SayLoGroupStore
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.contextWithPreferences
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.hex
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SayLoPeerStoreTest {
    private val alice = ByteArray(32) { 1 }.toDataByteArray()
    private val bob = ByteArray(32) { 2 }.toDataByteArray()

    @Test
    fun `two people find out about each other and then stop telling`() = runTest {
        val atAlice = phone()
        val atBob = phone()

        assertTrue(atAlice.writesTo(bob, at = atBob, from = alice))
        assertTrue(atBob.writesTo(alice, at = atAlice, from = bob))

        assertTrue(bob.hex() in atAlice.observe().first())
        assertTrue(alice.hex() in atBob.observe().first())
        assertFalse(atAlice.writesTo(bob, at = atBob, from = alice))
        assertFalse(atBob.writesTo(alice, at = atAlice, from = bob))
    }

    @Test
    fun `hellos that cross end after one answer each`() = runTest {
        val atAlice = phone()
        val atBob = phone()
        val fromAlice = atAlice.pendingMark(bob)
        val fromBob = atBob.pendingMark(alice)
        atAlice.markAnnounced(bob)
        atBob.markAnnounced(alice)
        atBob.onSeen(alice, fromAlice)
        atAlice.onSeen(bob, fromBob)

        assertTrue(atAlice.writesTo(bob, at = atBob, from = alice))
        assertTrue(atBob.writesTo(alice, at = atAlice, from = bob))

        assertFalse(atAlice.writesTo(bob, at = atBob, from = alice))
        assertFalse(atBob.writesTo(alice, at = atAlice, from = bob))
    }

    @Test
    fun `somebody who reinstalled is told again`() = runTest {
        val atAlice = phone()
        val atBob = phone()
        atAlice.writesTo(bob, at = atBob, from = alice)
        atBob.writesTo(alice, at = atAlice, from = bob)

        val atBobAgain = phone()
        atBobAgain.writesTo(alice, at = atAlice, from = bob)

        assertTrue(atAlice.writesTo(bob, at = atBobAgain, from = alice))
        assertTrue(alice.hex() in atBobAgain.observe().first())
    }

    @Test
    fun `says nothing when switched off`() = runTest {
        assertNull(phone(announces = false).pendingMark(bob))
    }

    @Test
    fun `a nickname gives SayLo away too`() = runTest {
        val nicknames = MutableStateFlow(mapOf(bob.hex() to "Bob"))

        assertEquals(setOf(bob.hex()), phone(nicknames = nicknames).observe().first())
    }

    /** Returns whether the message carried a mark. */
    private suspend fun SayLoPeerStore.writesTo(
        peer: AccountId,
        at: SayLoPeerStore,
        from: AccountId,
    ): Boolean {
        val mark = pendingMark(peer) ?: return false
        markAnnounced(peer)
        at.onSeen(from, mark)
        return true
    }

    private fun phone(
        announces: Boolean = true,
        nicknames: MutableStateFlow<Map<String, String>> = MutableStateFlow(emptyMap()),
    ): SayLoPeerStore {
        val context = contextWithPreferences()
        val settings = mockk<SayLoPrivacySettings> { every { announceSayLo } returns announces }
        return SayLoPeerStore(
            context = context,
            privacy = mockk<SayLoPrivacy> { every { this@mockk.settings } returns MutableStateFlow(settings) },
            nicknameStore = mockk { every { observeContactNicknames() } returns nicknames },
            groupStore = SayLoGroupStore(context),
        )
    }
}
