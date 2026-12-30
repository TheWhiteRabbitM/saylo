package io.paritytech.polkadotapp.feature_app_connect_impl.domain

import io.paritytech.polkadotapp.chains.multiNetwork.KnownChains
import io.paritytech.polkadotapp.chains.multiNetwork.connection.ChainConnectionRefCounter
import io.paritytech.polkadotapp.chains.multiNetwork.connection.withConnectionEnabled
import io.paritytech.polkadotapp.common.BuildConfig
import io.paritytech.polkadotapp.common.domain.model.AccountId
import io.paritytech.polkadotapp.common.utils.blake2b256
import io.paritytech.polkadotapp.common.utils.flatMap
import io.paritytech.polkadotapp.common.utils.runCancellableCatching
import io.paritytech.polkadotapp.feature_account_api.data.repository.AccountRepository
import io.paritytech.polkadotapp.feature_statement_store_api.data.Statement
import io.paritytech.polkadotapp.feature_statement_store_api.data.StatementStoreService
import io.paritytech.polkadotapp.feature_statement_store_api.data.StatementSubmitError
import io.paritytech.polkadotapp.feature_statement_store_api.data.StatementTopic
import io.paritytech.polkadotapp.feature_statement_store_api.data.TopicFilter
import io.paritytech.polkadotapp.feature_statement_store_api.domain.StatementStoreMessageProver
import io.paritytech.polkadotapp.feature_statement_store_api.domain.models.StatementExpiry
import io.paritytech.polkadotapp.feature_statement_store_api.domain.models.StatementTimestamp
import io.paritytech.polkadotapp.feature_statement_store_api.domain.prepareSignedStatement
import timber.log.Timber
import javax.inject.Inject

/** Keeps one public statement per app and account, and replaces it on every publish. */
class PublicFeedPublisher @Inject constructor(
    private val accountRepository: AccountRepository,
    private val proverFactory: StatementStoreMessageProver.Factory,
    private val statementStoreService: StatementStoreService,
    private val connectionRefCounter: ChainConnectionRefCounter,
    private val knownChains: KnownChains,
) {
    suspend fun publish(packageName: String, feed: ByteArray, basedOn: ByteArray?): FeedResult {
        return connectionRefCounter.withConnectionEnabled(knownChains.people, CONNECTION_LABEL) {
            runCancellableCatching { replaceFeed(feedPackage(packageName, isDebugSayLo = BuildConfig.DEBUG), feed, basedOn) }
                .onFailure { Timber.w(it, "Public feed was not published") }
                .getOrDefault(FeedResult.OFFLINE)
        }
    }

    private suspend fun replaceFeed(packageName: String, feed: ByteArray, basedOn: ByteArray?): FeedResult {
        val account = accountRepository.getWalletAccount()
        val prover = proverFactory.createKeyPairProver(account)
        val topic = publicFeedTopic(packageName, account.defaultAccountId())

        return currentFeed(topic, account.defaultAccountId(), prover).flatMap { current ->
            val expiry = feedExpiryAfter(current?.body?.expiry)

            when {
                !current?.body?.data?.blake2b256().contentEquals(basedOn) -> Result.success(FeedResult.CONFLICT)
                expiry == null -> Result.success(FeedResult.NO_SPACE)
                else -> {
                    val body = Statement.Body(channel = topic, expiry = expiry, topic1 = topic, topic2 = allFeedsTopic(packageName), data = feed)
                    val statement = prover.prepareSignedStatement(body)
                    statementStoreService.submitStatementOnce(statement).map { FeedResult.DONE }
                }
            }
        }
            .onFailure { Timber.w(it, "Public feed was not published") }
            .fold(onSuccess = { it }, onFailure = ::toFeedResult)
    }

    // Anyone can write under a public topic.
    private suspend fun currentFeed(topic: StatementTopic, author: AccountId, prover: StatementStoreMessageProver): Result<Statement?> {
        return statementStoreService.fetchStatements(TopicFilter.MatchAll(listOf(topic))).map { statements ->
            statements
                .filter { it.proof.publicKey.contentEquals(author.value) && it.body.channel.contentEquals(topic) }
                .filter { prover.verifyMessageProof(it.body, it.proof) }
                .maxByOrNull { it.body.expiry }
        }
    }

    private fun toFeedResult(error: Throwable): FeedResult = when (error) {
        is StatementSubmitError.NoRoom, is StatementSubmitError.NoAllowance -> FeedResult.NO_SPACE
        is StatementSubmitError.ChannelPriorityTooLow -> FeedResult.CONFLICT
        else -> FeedResult.OFFLINE
    }

    private companion object {
        const val CONNECTION_LABEL = "PublicFeed"
    }
}

/** A debug SayLo puts the posts of an app's debug build in the feed of its public one, so that testers see the real posts. */
internal fun feedPackage(packageName: String, isDebugSayLo: Boolean): String =
    if (isDebugSayLo) packageName.removeSuffix(".debug") else packageName

fun publicFeedTopic(packageName: String, account: AccountId): StatementTopic =
    ("saylo:feed:v1:$packageName:".encodeToByteArray() + account.value).blake2b256()

/** Every feed published through the same app carries it, so that a reader can find authors it has never heard of. */
fun allFeedsTopic(packageName: String): StatementTopic = "saylo:feeds:v1:$packageName".encodeToByteArray().blake2b256()

private const val FEED_PRIORITY_STEP_SECONDS = 1_000
private const val MAX_FEED_PRIORITY_STEP_SECONDS = 50

/**
 * When an account is full the node makes room by dropping statements with a lower expiry than the new one, and
 * rejects the new one if there are none. SayLo's messages carry the seconds since the protocol epoch, so a
 * number that counts much slower never pushes one of them out. Null if the feed on the network is already so
 * high that following it could.
 */
internal fun feedExpiryAfter(previous: ULong?): ULong? {
    val seconds = StatementTimestamp.currentEpochSeconds()
    val lowest = StatementExpiry.createWithPriority((seconds / FEED_PRIORITY_STEP_SECONDS).toUInt())
    val highest = StatementExpiry.createWithPriority((seconds / MAX_FEED_PRIORITY_STEP_SECONDS).toUInt())
    val next = previous?.let { maxOf(it + 1uL, lowest) } ?: lowest

    return next.takeIf { it <= highest }
}
