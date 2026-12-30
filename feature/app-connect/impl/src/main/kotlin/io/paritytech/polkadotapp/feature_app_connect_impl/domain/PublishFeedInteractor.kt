package io.paritytech.polkadotapp.feature_app_connect_impl.domain

import io.paritytech.polkadotapp.common.domain.model.CurrentTimeContext
import io.paritytech.polkadotapp.common.domain.privacy.SayLoPrivacy
import io.paritytech.polkadotapp.common.domain.privacy.SayLoSessionMode
import io.paritytech.polkadotapp.feature_account_api.data.repository.AccountRepository
import io.paritytech.polkadotapp.feature_app_connect_api.domain.AppPermission
import io.paritytech.polkadotapp.feature_chats_api.domain.profile.SayLoPhotoRepository
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

private const val MAX_FEED_BYTES = 8192
private const val MAX_MEDIA_BYTES = 95_000
private const val HASH_BYTES = 32
private val MIN_INTERVAL = 10.seconds
private val FEED_TIMEOUT = 45.seconds
private val MEDIA_TIMEOUT = 180.seconds

@OptIn(ExperimentalTime::class)
@Singleton
class PublishFeedInteractor @Inject constructor(
    private val appConnect: AppConnectInteractor,
    private val publisher: PublicFeedPublisher,
    private val mediaStore: PublicMediaStore,
    private val accountRepository: AccountRepository,
    private val privacy: SayLoPrivacy,
    private val currentTimeContext: CurrentTimeContext,
    private val photos: SayLoPhotoRepository,
) {
    private val publishLock = Mutex()
    private val mediaLock = Mutex()
    private val attempts = mutableMapOf<String, Instant>()

    /**
     * [callingPackage] must come from Android, never from the request itself. [profilePhoto] is the one in the feed,
     * empty when it has none, or null from an app that does not say.
     */
    suspend fun publish(callingPackage: String?, feed: ByteArray?, basedOn: ByteArray?, profilePhoto: ByteArray?): FeedResult =
        publish(callingPackage, feed, basedOn).also { result ->
            if (result == FeedResult.DONE && profilePhoto != null) offer(callingPackage, profilePhoto)
        }

    private fun offer(callingPackage: String?, photo: ByteArray) {
        val app = appConnect.connectedApp(callingPackage) ?: return
        photos.onAppPhoto(app.packageName, app.label, photo)
    }

    private suspend fun publish(callingPackage: String?, feed: ByteArray?, basedOn: ByteArray?): FeedResult =
        withTimeoutOrNull(FEED_TIMEOUT) {
            publishLock.withLock {
                val refusal = refusal(callingPackage, isValid = feed.fits(MAX_FEED_BYTES) && (basedOn == null || basedOn.size == HASH_BYTES))
                when {
                    refusal != null -> refusal
                    isTooSoon(callingPackage) -> FeedResult.TOO_OFTEN
                    else -> send(requireNotNull(callingPackage), requireNotNull(feed), basedOn)
                }
            }
        } ?: FeedResult.OFFLINE

    /** Not limited in time: a post can carry several images, and the claims they use up are the limit. */
    suspend fun storeMedia(callingPackage: String?, media: ByteArray?): MediaResult =
        withTimeoutOrNull(MEDIA_TIMEOUT) {
            mediaLock.withLock {
                refusal(callingPackage, isValid = media.fits(MAX_MEDIA_BYTES))?.toMediaResult()
                    ?: mediaStore.store(requireNotNull(callingPackage), requireNotNull(media))
            }
        } ?: networkProblem()

    // The panic PIN refuses with OFFLINE, and without a detail it would stand out from a real network problem.
    private fun FeedResult.toMediaResult() = if (this == FeedResult.OFFLINE) networkProblem() else MediaResult(this, null)

    private fun networkProblem() = MediaResult(FeedResult.OFFLINE, MediaStep.CHECK.timedOut(claimStep = null))

    private fun ByteArray?.fits(maxBytes: Int) = this != null && size in 1..maxBytes

    private suspend fun refusal(callingPackage: String?, isValid: Boolean): FeedResult? = when {
        AppPermission.PUBLIC_FEED !in appConnect.permissions(callingPackage).orEmpty() -> FeedResult.NOT_ALLOWED
        !isValid -> FeedResult.INVALID
        // The panic PIN must not show that there is an account, so it looks like a network problem.
        privacy.mode.value == SayLoSessionMode.DECOY -> FeedResult.OFFLINE
        !privacy.isOpenForOtherApps() -> FeedResult.LOCKED
        !accountRepository.areAccountsInitialized() -> FeedResult.NOT_ALLOWED
        else -> null
    }

    private suspend fun send(callingPackage: String, feed: ByteArray, basedOn: ByteArray?): FeedResult {
        attempts[callingPackage] = currentTimeContext.currentTime()
        return publisher.publish(callingPackage, feed, basedOn)
    }

    private fun isTooSoon(callingPackage: String?): Boolean {
        val last = attempts[callingPackage] ?: return false
        // A clock set back must not block the app until it catches up.
        return (currentTimeContext.currentTime() - last).absoluteValue < MIN_INTERVAL
    }
}
