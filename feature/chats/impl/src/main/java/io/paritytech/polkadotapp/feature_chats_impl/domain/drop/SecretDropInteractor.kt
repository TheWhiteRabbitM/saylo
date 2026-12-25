package io.paritytech.polkadotapp.feature_chats_impl.domain.drop

import io.novasama.substrate_sdk_android.encrypt.keypair.substrate.Sr25519Keypair
import io.novasama.substrate_sdk_android.encrypt.mnemonic.Mnemonic
import io.novasama.substrate_sdk_android.encrypt.mnemonic.MnemonicCreator
import io.paritytech.polkadotapp.chains.multiNetwork.KnownChains
import io.paritytech.polkadotapp.chains.multiNetwork.connection.ChainConnectionRefCounter
import io.paritytech.polkadotapp.chains.multiNetwork.connection.withConnectionEnabled
import io.paritytech.polkadotapp.common.domain.model.toDataByteArray
import io.paritytech.polkadotapp.common.utils.progressStallReport.StalenessReportCollector
import io.paritytech.polkadotapp.common.utils.runCancellableCatching
import io.paritytech.polkadotapp.feature_account_api.domain.usecase.AccountDerivationUseCase
import io.paritytech.polkadotapp.feature_chats_api.domain.derivation.ChatProductSubtreeProvider
import io.paritytech.polkadotapp.feature_statement_store_api.data.Statement
import io.paritytech.polkadotapp.feature_statement_store_api.data.StatementStoreService
import io.paritytech.polkadotapp.feature_statement_store_api.data.TopicFilter
import io.paritytech.polkadotapp.feature_statement_store_api.domain.StatementStoreMessageProver
import io.paritytech.polkadotapp.feature_statement_store_api.domain.models.StatementExpiry
import io.paritytech.polkadotapp.feature_statement_store_api.domain.prepareSignedStatement
import io.paritytech.polkadotapp.feature_statement_store_api.domain.slotAllocator.OnExistingAllocationStrategy
import io.paritytech.polkadotapp.feature_statement_store_api.domain.slotAllocator.SlotPriority
import io.paritytech.polkadotapp.feature_statement_store_api.domain.slotAllocator.StatementStoreSlotAllocator
import io.paritytech.polkadotapp.feature_statement_store_api.domain.slotAllocator.StatementStoreSlotHolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import java.security.SecureRandom
import javax.inject.Inject
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds

private const val CONNECTION_LABEL = "SecretDrop"

// A slot claimed today is honoured until the end of the day plus a day of grace, so 24 hours is what always holds.
private val DROP_LIFETIME = 24.hours
private val READ_TIMEOUT = 30.seconds

/**
 * A message left on the People chain's statement store under a phrase, with no sender or recipient named.
 * Leaving one takes a registered account; picking one up only takes the phrase.
 */
class SecretDropInteractor @Inject constructor(
    private val statementStore: StatementStoreService,
    private val slotAllocator: StatementStoreSlotAllocator,
    private val proverFactory: StatementStoreMessageProver.Factory,
    private val accountDerivation: AccountDerivationUseCase,
    private val chatProductSubtree: ChatProductSubtreeProvider,
    private val connectionRefCounter: ChainConnectionRefCounter,
    private val knownChains: KnownChains,
) {
    /** @return the phrase that opens the drop. */
    suspend fun leave(text: String): Result<String> = withContext(Dispatchers.Default) {
        runCancellableCatching {
            val phrase = newPhrase()
            val keys = SecretDropCodec.deriveKeys(phrase)
            val sealed = keys.seal(SecretDropMessage(text, System.currentTimeMillis() / 1000))

            connectionRefCounter.withConnectionEnabled(knownChains.people, CONNECTION_LABEL) {
                submitFromFreshAccount(keys.topic, sealed)
            }
            phrase
        }.onFailure { Timber.e(it, "Leaving a secret drop failed") }
    }

    /** @return the newest message under the phrase, or null when there is none. */
    suspend fun pickUp(normalizedPhrase: String): Result<SecretDropMessage?> = withContext(Dispatchers.Default) {
        runCancellableCatching {
            val keys = SecretDropCodec.deriveKeys(normalizedPhrase)

            val statements = connectionRefCounter.withConnectionEnabled(knownChains.people, CONNECTION_LABEL) {
                withTimeoutOrNull(READ_TIMEOUT) {
                    statementStore.fetchStatements(TopicFilter.MatchAll(listOf(keys.topic))).getOrThrow()
                }
            } ?: error("Statement store did not answer in $READ_TIMEOUT")

            statements.mapNotNull { keys.open(it.body.data) }.maxByOrNull { it.leftAtSeconds }
        }.onFailure { Timber.e(it, "Picking up a secret drop failed") }
    }

    // One account per drop: two drops, or a drop and a chat, never share a signer.
    private suspend fun submitFromFreshAccount(topic: ByteArray, sealed: ByteArray) {
        val junction = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        val path = "${chatProductSubtree.subtreePath()}//drop//$junction"
        val keypair = accountDerivation.deriveKeypair(path).getOrThrow() as Sr25519Keypair
        val account = keypair.publicKey.toDataByteArray()

        try {
            with(StalenessReportCollector.NoOp) {
                slotAllocator.allocate(
                    holder = StatementStoreSlotHolder.Local(account, path),
                    strategy = OnExistingAllocationStrategy.IGNORE,
                    priority = SlotPriority.Normal,
                )
            }.getOrThrow()

            val body = Statement.Body(
                expiry = StatementExpiry.createExpiringIn(DROP_LIFETIME),
                topic1 = topic,
                data = sealed,
            )
            val statement = proverFactory.createKeyPairProver(keypair).prepareSignedStatement(body)
            statementStore.submitStatement(statement).getOrThrow()
        } finally {
            // Forget the slot, or the daily renewal would keep paying for it with one of tomorrow's.
            withContext(NonCancellable) { slotAllocator.deallocateAllSlots(account) }
        }
    }

    // The leading words of a 12-word phrase are uniformly random; only the last one carries a checksum. 6 words = 66 bits.
    private fun newPhrase(): String {
        val words = MnemonicCreator.randomMnemonic(Mnemonic.Length.TWELVE).wordList.take(SECRET_DROP_WORDS)
        return checkNotNull(SecretDropCodec.normalizePhrase(words.joinToString(" ")))
    }
}
