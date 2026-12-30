package io.paritytech.polkadotapp.feature_chats_impl.domain.profile

import io.mockk.every
import io.mockk.mockk
import io.paritytech.polkadotapp.common.domain.model.AccountId
import io.paritytech.polkadotapp.common.domain.model.toDataByteArray
import io.paritytech.polkadotapp.feature_chats_api.domain.profile.MyProfilePhoto
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.SayLoGroupEnvelope
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.contextWithPreferences
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SayLoPhotoStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val bob = ByteArray(32) { 2 }.toDataByteArray()
    private val images = mockk<SayLoPhotoImages> { every { isPhoto(any()) } answers { !firstArg<ByteArray>().contentEquals(BROKEN) } }
    private val context by lazy { contextWithPreferences().also { every { it.filesDir } returns folder.root } }
    private val store by lazy { SayLoPhotoStore(context, images) }

    @Test
    fun `a contact gets each photo once`() {
        assertNull(store.pendingFor(bob))

        store.setMyPhoto(CAT)
        assertArrayEquals(CAT, announce())
        assertNull(store.pendingFor(bob))

        store.setMyPhoto(CAT)
        assertNull(store.pendingFor(bob))

        store.setMyPhoto(DOG)
        assertArrayEquals(DOG, announce())
    }

    @Test
    fun `removing the photo is told only to who has it`() {
        store.setMyPhoto(CAT)
        announce()
        store.setMyPhoto(null)

        assertEquals(0, announce()?.size)
        assertNull(store.pendingFor(bob))
        assertNull(store.pendingFor(ByteArray(32) { 3 }.toDataByteArray()))
    }

    @Test
    fun `somebody who reinstalled gets it again`() {
        store.setMyPhoto(CAT)
        announce()
        store.forgetAnnounced(bob)

        assertArrayEquals(CAT, announce())
    }

    @Test
    fun `a photo changed while the old one was going out is still pending`() {
        store.setMyPhoto(CAT)
        val pending = checkNotNull(store.pendingFor(bob))
        store.setMyPhoto(DOG)
        store.markAnnounced(bob, pending.revision)

        assertArrayEquals(DOG, announce())
    }

    @Test
    fun `the photo of an app is used only when asked and then follows it`() = runTest {
        store.onAppPhoto(XLO, "XLo", CAT)
        assertNull(mine().photo)
        assertEquals("XLo", mine().offeredBy)
        assertNull(store.pendingFor(bob))

        store.useAppPhoto()
        assertArrayEquals(CAT, mine().photo)
        assertTrue(mine().isFromApp)

        store.onAppPhoto(XLO, "XLo", DOG)
        assertArrayEquals(DOG, mine().photo)

        store.onAppPhoto("other.app", "Other", CAT)
        assertArrayEquals(DOG, mine().photo)

        store.onAppPhoto(XLO, "XLo", ByteArray(0))
        assertNull(mine().photo)
    }

    @Test
    fun `a photo chosen here no longer follows the app`() = runTest {
        store.onAppPhoto(XLO, "XLo", CAT)
        store.useAppPhoto()
        store.setMyPhoto(DOG)
        store.onAppPhoto(XLO, "XLo", CAT)

        assertArrayEquals(DOG, mine().photo)
        assertFalse(mine().isFromApp)
    }

    @Test
    fun `disconnecting the app keeps the photo but not the offer`() = runTest {
        store.onAppPhoto(XLO, "XLo", CAT)
        store.useAppPhoto()
        store.onAppDisconnected(XLO)

        assertArrayEquals(CAT, mine().photo)
        assertFalse(mine().isFromApp)
        assertNull(mine().offeredBy)
    }

    @Test
    fun `a contact's photo survives a restart and is replaced by the next`() {
        store.onPhotoReceived(bob, CAT)
        val first = checkNotNull(store.photoOf(bob))
        store.onPhotoReceived(bob, DOG)
        val second = checkNotNull(store.photoOf(bob))

        assertNotEquals(first, second)
        assertArrayEquals(DOG, File(second.removePrefix("file://")).readBytes())
        assertEquals(second, SayLoPhotoStore(context, images).photoOf(bob))
        assertEquals(1, File(folder.root, "contact_photos").list()?.size)

        store.onPhotoReceived(bob, ByteArray(0))
        assertNull(store.photoOf(bob))
        assertEquals(0, File(folder.root, "contact_photos").list()?.size)
    }

    @Test
    fun `what is not a small photo is ignored`() = runTest {
        store.onPhotoReceived(bob, CAT)
        val before = store.photoOf(bob)
        store.onPhotoReceived(bob, BROKEN)
        store.onAppPhoto(XLO, "XLo", BROKEN)

        assertEquals(before, store.photoOf(bob))
        assertNull(mine().offeredBy)
    }

    @Test
    fun `the message carries the photo and nothing else reads it`() {
        val wire = SayLoPhotoMessage.encode(CAT)

        assertArrayEquals(CAT, SayLoPhotoMessage.parse(wire))
        assertEquals(0, SayLoPhotoMessage.parse(SayLoPhotoMessage.encode(ByteArray(0)))?.size)
        assertNull(SayLoGroupEnvelope.parse(wire))
        assertNull(SayLoPhotoMessage.parse("hello"))
        assertNull(SayLoPhotoMessage.parse(wire.dropLast(5)))
        assertNull(SayLoPhotoMessage.parse(wire + "A".repeat(8_000)))
    }

    private fun announce(contact: AccountId = bob): ByteArray? =
        store.pendingFor(contact)?.also { store.markAnnounced(contact, it.revision) }?.photo

    private suspend fun mine(): MyProfilePhoto = store.observeMyPhoto().first()

    private companion object {
        const val XLO = "app.xlo.android"
        val CAT = byteArrayOf(1, 2, 3)
        val DOG = byteArrayOf(4, 5, 6)
        val BROKEN = byteArrayOf(9)
    }
}
