package io.paritytech.polkadotapp.feature_app_connect_impl

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.paritytech.polkadotapp.common.domain.model.CurrentTimeContext
import io.paritytech.polkadotapp.common.domain.privacy.SayLoPrivacy
import io.paritytech.polkadotapp.common.domain.privacy.SayLoSessionMode
import io.paritytech.polkadotapp.feature_account_api.data.repository.AccountRepository
import io.paritytech.polkadotapp.feature_app_connect_api.domain.AppPermission
import io.paritytech.polkadotapp.feature_app_connect_impl.domain.AppConnectInteractor
import io.paritytech.polkadotapp.feature_app_connect_impl.domain.AppRequestGate
import io.paritytech.polkadotapp.feature_app_connect_impl.domain.FeedResult
import io.paritytech.polkadotapp.feature_app_connect_impl.domain.MediaResult
import io.paritytech.polkadotapp.feature_app_connect_impl.domain.PublicFeedPublisher
import io.paritytech.polkadotapp.feature_app_connect_impl.domain.PublicMediaStore
import io.paritytech.polkadotapp.feature_app_connect_impl.domain.PublishFeedInteractor
import io.paritytech.polkadotapp.feature_chats_api.domain.profile.SayLoPhotoRepository
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalTime::class)
class PublishFeedInteractorTest {
    private var now = Instant.fromEpochSeconds(1_800_000_000)
    private var permissions: Set<AppPermission>? = setOf(AppPermission.PUBLIC_FEED)
    private val mode = MutableStateFlow(SayLoSessionMode.NORMAL)
    private var open = true

    private val appConnect = mockk<AppConnectInteractor> {
        every { permissions(any()) } answers { permissions }
        every { connectedApp(any()) } returns mockk {
            every { packageName } returns XLO
            every { label } returns "XLo"
        }
    }
    private val publisher = mockk<PublicFeedPublisher> { coEvery { publish(any(), any(), any()) } returns FeedResult.DONE }
    private val mediaStore = mockk<PublicMediaStore> { coEvery { store(any(), any()) } returns MediaResult(FeedResult.DONE, null) }
    private val accounts = mockk<AccountRepository> { coEvery { areAccountsInitialized() } returns true }
    private val privacy = mockk<SayLoPrivacy> {
        every { mode } returns this@PublishFeedInteractorTest.mode
        every { isOpenForOtherApps() } answers { open }
    }
    private val photos = mockk<SayLoPhotoRepository>(relaxed = true)
    private val interactor = PublishFeedInteractor(appConnect, publisher, mediaStore, AppRequestGate(appConnect, accounts, privacy), CurrentTimeContext { now }, photos)

    @Test
    fun `an app with the permission publishes under its own name`() = runTest {
        assertEquals(FeedResult.DONE, publish())
        coVerify(exactly = 1) { publisher.publish(XLO, FEED, null) }
    }

    @Test
    fun `an app that is not connected or did not ask for it cannot publish`() = runTest {
        permissions = null
        assertEquals(FeedResult.NOT_ALLOWED, publish())

        permissions = emptySet()
        assertEquals(FeedResult.NOT_ALLOWED, publish())
        assertNothingSent()
    }

    @Test
    fun `wrong sizes are refused`() = runTest {
        assertEquals(FeedResult.INVALID, publish(feed = null))
        assertEquals(FeedResult.INVALID, publish(feed = ByteArray(0)))
        assertEquals(FeedResult.INVALID, publish(feed = ByteArray(8193)))
        assertEquals(FeedResult.INVALID, publish(basedOn = ByteArray(31)))
        assertNothingSent()
    }

    @Test
    fun `nothing is published while SayLo is locked or under the panic PIN`() = runTest {
        open = false
        assertEquals(FeedResult.LOCKED, publish())

        mode.value = SayLoSessionMode.DECOY
        assertEquals(FeedResult.OFFLINE, publish())
        assertNothingSent()
    }

    @Test
    fun `an app has to wait between attempts`() = runTest {
        publish()
        now += 9.seconds
        assertEquals(FeedResult.TOO_OFTEN, publish())

        now += 1.seconds
        assertEquals(FeedResult.DONE, publish())
    }

    @Test
    fun `a network that never answers ends the call`() = runTest {
        coEvery { publisher.publish(any(), any(), any()) } coAnswers { awaitCancellation() }

        assertEquals(FeedResult.OFFLINE, publish())
    }

    @Test
    fun `the images of a post and the post itself do not have to wait`() = runTest {
        repeat(4) { assertEquals(FeedResult.DONE, interactor.storeMedia(XLO, FEED).result) }

        assertEquals(FeedResult.DONE, publish())
        assertEquals(FeedResult.DONE, interactor.storeMedia(XLO, FEED).result)
    }

    @Test
    fun `images follow the same rules as posts`() = runTest {
        assertEquals(FeedResult.INVALID, interactor.storeMedia(XLO, null).result)
        assertEquals(FeedResult.INVALID, interactor.storeMedia(XLO, ByteArray(95_001)).result)

        open = false
        assertEquals(FeedResult.LOCKED, interactor.storeMedia(XLO, FEED).result)

        mode.value = SayLoSessionMode.DECOY
        assertEquals(MediaResult(FeedResult.OFFLINE, "check: timed out"), interactor.storeMedia(XLO, FEED))

        permissions = emptySet()
        assertEquals(FeedResult.NOT_ALLOWED, interactor.storeMedia(XLO, FEED).result)
        coVerify(exactly = 0) { mediaStore.store(any(), any()) }
    }

    @Test
    fun `the photo is offered only once the feed is out`() = runTest {
        open = false
        interactor.publish(XLO, FEED, basedOn = null, profilePhoto = PHOTO)
        verify(exactly = 0) { photos.onAppPhoto(any(), any(), any()) }

        open = true
        now += 10.seconds
        interactor.publish(XLO, FEED, basedOn = null, profilePhoto = PHOTO)
        verify(exactly = 1) { photos.onAppPhoto(XLO, "XLo", PHOTO) }
    }

    @Test
    fun `an app that says nothing about a photo leaves it alone`() = runTest {
        publish()
        verify(exactly = 0) { photos.onAppPhoto(any(), any(), any()) }
    }

    private suspend fun publish(feed: ByteArray? = FEED, basedOn: ByteArray? = null) =
        interactor.publish(XLO, feed, basedOn, profilePhoto = null)

    private fun assertNothingSent() = coVerify(exactly = 0) { publisher.publish(any(), any(), any()) }

    private companion object {
        const val XLO = "app.xlo.android"
        val FEED = byteArrayOf(1, 2, 3)
        val PHOTO = byteArrayOf(4, 5)
    }
}
