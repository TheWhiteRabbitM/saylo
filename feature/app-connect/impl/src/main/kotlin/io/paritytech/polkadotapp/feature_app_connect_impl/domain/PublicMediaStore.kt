package io.paritytech.polkadotapp.feature_app_connect_impl.domain

import io.novasama.substrate_sdk_android.encrypt.keypair.substrate.Sr25519Keypair
import io.paritytech.polkadotapp.chains.multiNetwork.KnownChains
import io.paritytech.polkadotapp.chains.multiNetwork.connection.ChainConnectionRefCounter
import io.paritytech.polkadotapp.chains.multiNetwork.connection.withConnectionEnabled
import io.paritytech.polkadotapp.common.data.cache.CacheableDataConsistency
import io.paritytech.polkadotapp.common.domain.model.AccountId
import io.paritytech.polkadotapp.common.domain.model.intoAccountId
import io.paritytech.polkadotapp.common.domain.model.toDataByteArray
import io.paritytech.polkadotapp.common.utils.blake2b256
import io.paritytech.polkadotapp.common.utils.coerceToUnit
import io.paritytech.polkadotapp.common.utils.flatMap
import io.paritytech.polkadotapp.common.utils.progressStallReport.StalenessReportCollector
import io.paritytech.polkadotapp.common.utils.runCancellableCatching
import io.paritytech.polkadotapp.feature_account_api.domain.usecase.AccountDerivationUseCase
import io.paritytech.polkadotapp.feature_transaction_storage_api.domain.TransactionStorageRepository
import io.paritytech.polkadotapp.feature_transaction_storage_api.domain.TransactionStorageService
import io.paritytech.polkadotapp.feature_transaction_storage_api.domain.slotAllocator.TransactionStorageSlotAllocationError
import io.paritytech.polkadotapp.feature_transaction_storage_api.domain.slotAllocator.TransactionStorageSlotAllocator
import io.paritytech.polkadotapp.feature_transactions.api.data.origins.SignedOrigins
import io.paritytech.polkadotapp.feature_transactions.api.data.origins.signedOriginSr25519PrivateKey
import io.paritytech.polkadotapp.feature_transactions.api.domain.model.TransactionOrigin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import java.math.BigInteger
import javax.inject.Inject
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** Puts an image of a public post on the Bulletin chain as it is, readable by anyone for about four weeks, or two if it could not be renewed. */
class PublicMediaStore @Inject constructor(
    private val accountDerivation: AccountDerivationUseCase,
    private val slotAllocator: TransactionStorageSlotAllocator,
    private val storageRepository: TransactionStorageRepository,
    private val storageService: TransactionStorageService,
    private val signedOrigins: SignedOrigins,
    private val connectionRefCounter: ChainConnectionRefCounter,
    private val knownChains: KnownChains,
) {
    suspend fun store(packageName: String, media: ByteArray): MediaResult {
        val step = MutableStateFlow(MediaStep.KEYS)
        val claimProgress = ClaimProgress()
        val start = TimeSource.Monotonic.markNow()
        val stored = withTimeoutOrNull(STORE_TIMEOUT) { tryStore(packageName, media, step, claimProgress) }
        Timber.i("Public media: ${step.value}, ${stored?.coerceToUnit()}")
        stored?.onSuccess { keypair -> renewOnce(media, keypair, timeout = minOf(RENEW_TIMEOUT, STORE_TIMEOUT - start.elapsedNow())) }

        return when (val error = stored?.exceptionOrNull()) {
            null -> if (stored != null) MediaResult(FeedResult.DONE, null) else MediaResult(FeedResult.OFFLINE, step.value.timedOut(claimProgress.lastStep))
            else -> MediaResult(toFeedResult(error), step.value.failed(error, claimProgress.lastStep))
        }
    }

    private suspend fun tryStore(packageName: String, media: ByteArray, step: MutableStateFlow<MediaStep>, claimProgress: ClaimProgress): Result<Sr25519Keypair> =
        runCancellableCatching {
            // The account belongs to this image alone, so a retry finds what an earlier attempt already did. Its
            // path is not the one of chat attachments: a public post must not lead to them.
            val junction = (packageName.encodeToByteArray() + media.blake2b256()).blake2b256()
                .take(JUNCTION_BYTES).joinToString("") { "%02x".format(it) }
            val keypair = accountDerivation.deriveKeypair("//saylo//public-media//$junction").getOrThrow() as Sr25519Keypair

            storeOnce(media, keypair, step, claimProgress).map { keypair }
        }
            .flatMap { it }
            .onFailure { Timber.w(it, "Public media was not stored") }

    private suspend fun storeOnce(media: ByteArray, keypair: Sr25519Keypair, step: MutableStateFlow<MediaStep>, claimProgress: ClaimProgress): Result<Unit> {
        val account = keypair.publicKey.intoAccountId()
        step.value = MediaStep.CHECK

        // The claim needs People, and SayLo may have been started just for this: connect both at once.
        return connectionRefCounter.withConnectionEnabled(setOf(knownChains.bulletIn, knownChains.people), CONNECTION_LABEL) {
            isStoredBy(account).flatMap { isStored ->
                if (isStored) {
                    Result.success(Unit)
                } else {
                    step.value = MediaStep.CLAIM
                    with<StalenessReportCollector, _>(claimProgress) { slotAllocator.ensureCanSubmit(account, sparing = true) }
                        .flatMap { originOf(keypair) }
                        .flatMap { origin ->
                            step.value = MediaStep.STORE
                            storageService.store(media, origin)
                        }
                        .map { }
                }
            }
        }
    }

    // The image is already there: whatever happens here only decides how long it stays.
    private suspend fun renewOnce(media: ByteArray, keypair: Sr25519Keypair, timeout: Duration) {
        if (media.size > MAX_RENEWABLE_BYTES) return

        withTimeoutOrNull(timeout) {
            runCancellableCatching {
                connectionRefCounter.withConnectionEnabled(knownChains.bulletIn, CONNECTION_LABEL) {
                    isRenewedBy(keypair.publicKey.intoAccountId()).flatMap { isRenewed ->
                        if (isRenewed) Result.success(Unit) else originOf(keypair).flatMap { storageService.renew(media, it) }
                    }
                }
            }
                .flatMap { it }
                .onFailure { Timber.w(it, "Public media was not renewed") }
        } ?: Timber.w("Public media was not renewed in time")
    }

    private suspend fun isRenewedBy(account: AccountId): Result<Boolean> {
        return storageRepository.getAuthorization(knownChains.bulletIn, account, CacheableDataConsistency.CONSISTENT_WITH_REMOTE)
            .map { authorization -> authorization != null && authorization.extent.extra.bytesPermanent > BigInteger.ZERO }
    }

    private fun originOf(keypair: Sr25519Keypair): Result<TransactionOrigin> =
        signedOrigins.signedOriginSr25519PrivateKey((keypair.privateKey + keypair.nonce).toDataByteArray())

    private suspend fun isStoredBy(account: AccountId): Result<Boolean> {
        return storageRepository.canAccountPromote(knownChains.bulletIn, account).flatMap { isAuthorized ->
            if (isAuthorized) {
                storageRepository.getAuthorization(knownChains.bulletIn, account, CacheableDataConsistency.CONSISTENT_WITH_REMOTE)
                    .map { authorization -> authorization != null && authorization.extent.transactions > BigInteger.ZERO }
            } else {
                Result.success(false)
            }
        }
    }

    private fun toFeedResult(error: Throwable): FeedResult =
        if (error is TransactionStorageSlotAllocationError.NoFreeClaim) FeedResult.NO_SPACE else FeedResult.OFFLINE

    private companion object {
        val STORE_TIMEOUT = 170.seconds
        val RENEW_TIMEOUT = 30.seconds

        // One claim pays for renewing this much and no more.
        const val MAX_RENEWABLE_BYTES = 100 * 1024
        const val CONNECTION_LABEL = "PublicMedia"
        const val JUNCTION_BYTES = 16
    }
}
