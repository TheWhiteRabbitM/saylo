package io.paritytech.polkadotapp.feature_chats_impl.data.hop.upload

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import io.novasama.substrate_sdk_android.encrypt.keypair.substrate.Sr25519Keypair
import io.novasama.substrate_sdk_android.hash.Hasher.blake2b256
import io.paritytech.polkadotapp.chains.multiNetwork.KnownChains
import io.paritytech.polkadotapp.chains.multiNetwork.connection.ChainConnectionRefCounter
import io.paritytech.polkadotapp.chains.multiNetwork.connection.withConnectionEnabled
import io.paritytech.polkadotapp.common.domain.model.intoAccountId
import io.paritytech.polkadotapp.common.domain.model.toDataByteArray
import io.paritytech.polkadotapp.common.utils.progressStallReport.StalenessReportCollector
import io.paritytech.polkadotapp.feature_account_api.domain.usecase.AccountDerivationUseCase
import io.paritytech.polkadotapp.feature_chats_api.domain.derivation.ChatProductSubtreeProvider
import io.paritytech.polkadotapp.feature_chats_api.domain.model.HopTicket
import io.paritytech.polkadotapp.feature_chats_impl.data.hop.encryption.HopEncryption
import io.paritytech.polkadotapp.feature_chats_impl.data.hop.encryption.HopTicketKeyDerivation
import io.paritytech.polkadotapp.feature_chats_impl.data.hop.model.HopPoolEntryPayload
import io.paritytech.polkadotapp.feature_chats_impl.data.hop.model.VersionedHopPoolEntry
import io.paritytech.polkadotapp.feature_chats_impl.data.hop.transfer.TerminalTransferException
import io.paritytech.polkadotapp.feature_transaction_storage_api.domain.TransactionStorageService
import io.paritytech.polkadotapp.feature_transaction_storage_api.domain.slotAllocator.TransactionStorageSlotAllocator
import io.paritytech.polkadotapp.feature_transactions.api.data.origins.SignedOrigins
import io.paritytech.polkadotapp.feature_transactions.api.data.origins.signedOriginSr25519PrivateKey
import io.novasama.substrate_sdk_android.koltinx_serialization_scale.binary.BinaryScale
import kotlinx.serialization.encodeToByteArray
import timber.log.Timber
import java.io.ByteArrayOutputStream
import javax.inject.Inject
import kotlin.math.roundToInt

/**
 * Keeps a small encrypted attachment on the Bulletin chain itself, for when there is no HOP server.
 * The recipient reads it back over bitswap with the same ticket. Data is retained for about two weeks.
 */
class BulletinBlobStore @Inject constructor(
    private val ticketKeyDerivation: HopTicketKeyDerivation,
    private val accountDerivation: AccountDerivationUseCase,
    private val chatProductSubtree: ChatProductSubtreeProvider,
    private val slotAllocator: TransactionStorageSlotAllocator,
    private val storageService: TransactionStorageService,
    private val signedOrigins: SignedOrigins,
    private val knownChains: KnownChains,
    private val connectionRefCounter: ChainConnectionRefCounter,
) {
    /** Re-encodes images until they fit; anything else must already be small enough. */
    fun fit(bytes: ByteArray, mimeType: String): ByteArray {
        if (bytes.size <= MAX_PAYLOAD_BYTES) return bytes

        val isStillImage = mimeType.startsWith("image/") && mimeType != "image/gif"
        val source = if (isStillImage) BitmapFactory.decodeByteArray(bytes, 0, bytes.size) else null
        source ?: throw TerminalTransferException("Without a HOP server only photos can be sent (max ${MAX_PAYLOAD_BYTES / 1000} KB)")

        for (side in MAX_SIDES) {
            val scale = (side.toFloat() / maxOf(source.width, source.height)).coerceAtMost(1f)
            val scaled = Bitmap.createScaledBitmap(
                source,
                (source.width * scale).roundToInt().coerceAtLeast(1),
                (source.height * scale).roundToInt().coerceAtLeast(1),
                true
            )

            for (quality in QUALITIES) {
                val output = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, quality, output)
                if (output.size() <= MAX_PAYLOAD_BYTES) return output.toByteArray()
            }
        }

        throw TerminalTransferException("Photo cannot be compressed below ${MAX_PAYLOAD_BYTES / 1000} KB")
    }

    /** @return the identifier of the stored blob, as carried in the chat message. */
    suspend fun store(payload: ByteArray, ticket: HopTicket): ByteArray {
        val envelope: VersionedHopPoolEntry = VersionedHopPoolEntry.V1(HopPoolEntryPayload.Inline(payload))
        val encrypted = HopEncryption(ticketKeyDerivation.deriveEncryptionKey(ticket))
            .encrypt(BinaryScale.encodeToByteArray(envelope))

        // One upload account per attachment, so uploads are not linkable to each other on chain. It is
        // derived from our own keys (the recipient knows the ticket and must not be able to spend the
        // leftover allowance), and is stable for a ticket so that a retry reuses the claimed slot.
        val junction = ticket.bytes.blake2b256().take(8).joinToString("") { "%02x".format(it) }
        val keypair = accountDerivation.deriveKeypair("${chatProductSubtree.subtreePath()}//hop//$junction")
            .getOrThrow() as Sr25519Keypair

        with(StalenessReportCollector.NoOp) {
            slotAllocator.ensureCanSubmit(keypair.publicKey.intoAccountId())
        }.getOrThrow()

        connectionRefCounter.withConnectionEnabled(knownChains.bulletIn, "BulletinBlobStore") {
            val secret = (keypair.privateKey + keypair.nonce).toDataByteArray()
            val origin = signedOrigins.signedOriginSr25519PrivateKey(secret).getOrThrow()
            storageService.store(encrypted, origin).getOrThrow()
        }
        Timber.i("Attachment stored on Bulletin (${encrypted.size} bytes)")

        return encrypted.blake2b256()
    }

    private companion object {
        const val MAX_PAYLOAD_BYTES = 90_000
        val MAX_SIDES = listOf(1600, 1280, 1024, 800, 640, 480)
        val QUALITIES = listOf(80, 65, 50)
    }
}
