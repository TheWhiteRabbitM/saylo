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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import java.math.BigInteger
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

/** Puts an image of a public post on the Bulletin chain as it is, readable by anyone for about two weeks. */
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
        val stored = withTimeoutOrNull(STORE_TIMEOUT) { tryStore(packageName, media, step, claimProgress) }
        Timber.i("Public media: ${step.value}, $stored")

        return when (val error = stored?.exceptionOrNull()) {
            null -> if (stored != null) MediaResult(FeedResult.DONE, null) else MediaResult(FeedResult.OFFLINE, step.value.timedOut(claimProgress.lastStep))
            else -> MediaResult(toFeedResult(error), step.value.failed(error, claimProgress.lastStep))
        }
    }

    private suspend fun tryStore(packageName: String, media: ByteArray, step: MutableStateFlow<MediaStep>, claimProgress: ClaimProgress): Result<Unit> =
        runCancellableCatching {
            // The account belongs to this image alone, so a retry finds what an earlier attempt already did. Its
            // path is not the one of chat attachments: a public post must not lead to them.
            val junction = (packageName.encodeToByteArray() + media.blake2b256()).blake2b256()
                .take(JUNCTION_BYTES).joinToString("") { "%02x".format(it) }
            val keypair = accountDerivation.deriveKeypair("//saylo//public-media//$junction").getOrThrow() as Sr25519Keypair

            storeOnce(media, keypair, step, claimProgress)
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
                        .flatMap { signedOrigins.signedOriginSr25519PrivateKey((keypair.privateKey + keypair.nonce).toDataByteArray()) }
                        .flatMap { origin ->
                            step.value = MediaStep.STORE
                            storageService.store(media, origin)
                        }
                        .map { }
                }
            }
        }
    }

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
        const val CONNECTION_LABEL = "PublicMedia"
        const val JUNCTION_BYTES = 16
    }
}
