package io.paritytech.polkadotapp.app.root.domain.debug

import io.novasama.substrate_sdk_android.encrypt.keypair.substrate.SubstrateKeypairFactory
import io.novasama.substrate_sdk_android.encrypt.keypair.substrate.Sr25519Keypair
import io.novasama.substrate_sdk_android.encrypt.EncryptionType
import io.paritytech.polkadotapp.chains.multiNetwork.KnownChains
import io.paritytech.polkadotapp.chains.multiNetwork.connection.ChainConnectionRefCounter
import io.paritytech.polkadotapp.chains.multiNetwork.connection.withConnectionEnabled
import io.paritytech.polkadotapp.common.domain.model.intoAccountId
import io.paritytech.polkadotapp.common.domain.model.toDataByteArray
import io.paritytech.polkadotapp.common.utils.flatMap
import io.paritytech.polkadotapp.common.utils.progressStallReport.StalenessReportCollector
import io.paritytech.polkadotapp.feature_transaction_storage_api.domain.TransactionStorageService
import io.paritytech.polkadotapp.feature_transaction_storage_api.domain.slotAllocator.TransactionStorageSlotAllocator
import io.paritytech.polkadotapp.feature_transactions.api.data.origins.SignedOrigins
import io.paritytech.polkadotapp.feature_transactions.api.data.origins.signedOriginSr25519PrivateKey
import timber.log.Timber
import java.security.SecureRandom
import javax.inject.Inject

/**
 * Stores a tiny public test blob on the Bulletin chain from a throwaway account, so it can be read
 * back from any public node. The blob carries no user data.
 */
class BulletinStoreTestUseCase @Inject constructor(
    private val slotAllocator: TransactionStorageSlotAllocator,
    private val storageService: TransactionStorageService,
    private val signedOrigins: SignedOrigins,
    private val knownChains: KnownChains,
    private val connectionRefCounter: ChainConnectionRefCounter,
) {
    /** @return the blake2b-256 hash of the stored blob. */
    suspend operator fun invoke(): Result<String> = runCatching {
        val random = SecureRandom()
        val seed = ByteArray(32).also(random::nextBytes)
        val marker = ByteArray(8).also(random::nextBytes).joinToString("") { "%02x".format(it) }
        val keypair = SubstrateKeypairFactory.generate(EncryptionType.SR25519, seed) as Sr25519Keypair
        // The signer rebuilds the key from the 64-byte secret (key + nonce), not from the 32-byte seed.
        val secret = keypair.privateKey + keypair.nonce
        val account = keypair.publicKey.intoAccountId()

        with(StalenessReportCollector.NoOp) {
            slotAllocator.ensureCanSubmit(account)
        }.getOrThrow()

        connectionRefCounter.withConnectionEnabled(knownChains.bulletIn, "BulletinStoreTest") {
            signedOrigins.signedOriginSr25519PrivateKey(secret.toDataByteArray())
                .flatMap { origin -> storageService.store("SayLo bulletin test $marker".encodeToByteArray(), origin) }
                .getOrThrow()
        }
    }.onSuccess { Timber.i("Bulletin test stored, hash=$it") }
        .onFailure { Timber.e(it, "Bulletin test failed") }
}
