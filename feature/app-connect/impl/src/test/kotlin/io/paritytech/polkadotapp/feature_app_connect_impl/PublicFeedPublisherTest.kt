package io.paritytech.polkadotapp.feature_app_connect_impl

import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.novasama.substrate_sdk_android.encrypt.SignatureWrapper
import io.paritytech.polkadotapp.chains.multiNetwork.KnownChains
import io.paritytech.polkadotapp.chains.multiNetwork.connection.RealChainConnectionRefCounter
import io.paritytech.polkadotapp.common.domain.model.intoAccountId
import io.paritytech.polkadotapp.common.utils.blake2b256
import io.paritytech.polkadotapp.feature_account_api.data.repository.AccountRepository
import io.paritytech.polkadotapp.feature_account_api.domain.model.MetaAccount
import io.paritytech.polkadotapp.feature_app_connect_impl.domain.FeedResult
import io.paritytech.polkadotapp.feature_app_connect_impl.domain.PublicFeedPublisher
import io.paritytech.polkadotapp.feature_app_connect_impl.domain.allFeedsTopic
import io.paritytech.polkadotapp.feature_app_connect_impl.domain.feedPackage
import io.paritytech.polkadotapp.feature_app_connect_impl.domain.publicFeedTopic
import io.paritytech.polkadotapp.feature_statement_store_api.data.Statement
import io.paritytech.polkadotapp.feature_statement_store_api.data.StatementStoreService
import io.paritytech.polkadotapp.feature_statement_store_api.data.StatementSubmitError
import io.paritytech.polkadotapp.feature_statement_store_api.data.StatementsPage
import io.paritytech.polkadotapp.feature_statement_store_api.data.TopicFilter
import io.paritytech.polkadotapp.feature_statement_store_api.data.models.StatementStoreMessageProof
import io.paritytech.polkadotapp.feature_statement_store_api.domain.NeededIdentityStatements
import io.paritytech.polkadotapp.feature_statement_store_api.domain.StatementStoreMessageProver
import io.paritytech.polkadotapp.feature_statement_store_api.domain.models.StatementExpiry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PublicFeedPublisherTest {
    private val node = FakeNode()
    private val account = mockk<MetaAccount> { every { defaultAccountId() } returns ACCOUNT }
    private val accounts = mockk<AccountRepository> { coEvery { getWalletAccount() } returns account }
    private val prover = mockk<StatementStoreMessageProver> {
        coEvery { generateMessageProof(any()) } returns proof(VALID)
        coEvery { verifyMessageProof(any(), any()) } answers { secondArg<StatementStoreMessageProof>().signature.signature.contentEquals(VALID) }
    }
    private val provers = mockk<StatementStoreMessageProver.Factory> { every { createKeyPairProver(account) } returns prover }
    private val chains = KnownChains(people = "people", assetHub = "hub", bulletIn = "bulletin", hydration = null)
    private val needed = object : NeededIdentityStatements {
        var result: Result<ULong?> = Result.success(null)

        override suspend fun lowestExpiry() = result
    }
    private val publisher = PublicFeedPublisher(accounts, provers, node, RealChainConnectionRefCounter(), chains, setOf(needed))

    @Test
    fun `each publish replaces the feed before it`() = runTest {
        assertEquals(FeedResult.DONE, publisher.publish(XLO, FIRST, basedOn = null))
        assertEquals(FeedResult.DONE, publisher.publish(XLO, SECOND, basedOn = FIRST.blake2b256()))

        val stored = node.statements.single()
        assertArrayEquals(SECOND, stored.body.data)
        assertArrayEquals(publicFeedTopic(XLO, ACCOUNT), stored.body.topic1)
        assertArrayEquals(publicFeedTopic(XLO, ACCOUNT), stored.body.channel)
    }

    @Test
    fun `two apps never share a feed`() = runTest {
        publisher.publish(XLO, FIRST, basedOn = null)
        publisher.publish("another.app", SECOND, basedOn = null)

        assertEquals(2, node.statements.size)
        assertFalse(publicFeedTopic(XLO, ACCOUNT).contentEquals(publicFeedTopic("another.app", ACCOUNT)))
    }

    @Test
    fun `a debug build adds to the feed of the public one`() = runTest {
        publisher.publish(XLO, FIRST, basedOn = null)

        assertEquals(FeedResult.CONFLICT, publisher.publish("$XLO.debug", SECOND, basedOn = null))
        assertEquals(FeedResult.DONE, publisher.publish("$XLO.debug", SECOND, basedOn = FIRST.blake2b256()))
        assertArrayEquals(publicFeedTopic(XLO, ACCOUNT), node.statements.single().body.topic1)
        assertArrayEquals(allFeedsTopic(XLO), node.statements.single().body.topic2)
    }

    @Test
    fun `the public SayLo keeps the feeds of debug builds apart`() {
        assertEquals("$XLO.debug", feedPackage("$XLO.debug", isDebugSayLo = false))
    }

    @Test
    fun `the feeds of one app share a topic and those of another app do not`() = runTest {
        publisher.publish(XLO, FIRST, basedOn = null)

        assertArrayEquals(allFeedsTopic(XLO), node.statements.single().body.topic2)
        assertFalse(allFeedsTopic(XLO).contentEquals(allFeedsTopic("another.app")))
    }

    @Test
    fun `nothing is sent when the network holds another feed than the app read`() = runTest {
        publisher.publish(XLO, FIRST, basedOn = null)

        assertEquals(FeedResult.CONFLICT, publisher.publish(XLO, SECOND, basedOn = null))
        assertEquals(FeedResult.CONFLICT, publisher.publish(XLO, SECOND, basedOn = SECOND.blake2b256()))
        assertArrayEquals(FIRST, node.statements.single().body.data)
    }

    @Test
    fun `a full account refuses the feed and keeps every message`() = runTest {
        val messages = List(MAX_COUNT) { message(size = 100, age = it.toULong()) }
        node.statements += messages

        assertEquals(FeedResult.NO_SPACE, publisher.publish(XLO, FIRST, basedOn = null))
        assertEquals(messages, node.statements)
    }

    @Test
    fun `a full account gives the feed the place of its oldest settled statement`() = runTest {
        val settled = List(3) { message(size = 100, age = MONTH - it.toULong() * DAY) }
        val recent = List(MAX_COUNT - 3) { message(size = 100, age = it.toULong()) }
        node.statements += settled + recent

        assertEquals(FeedResult.DONE, publisher.publish(XLO, FIRST, basedOn = null))
        assertEquals(FeedResult.DONE, publisher.publish(XLO, SECOND, basedOn = FIRST.blake2b256()))

        assertEquals((settled.drop(1) + recent).toSet(), node.statements.filter { it.body.topic1 == null }.toSet())
        assertArrayEquals(SECOND, node.statements.single { it.body.topic1 != null }.body.data)
    }

    @Test
    fun `an old statement that is still needed keeps its place`() = runTest {
        val waiting = message(size = 100, age = MONTH)
        val messages = List(MAX_COUNT - 1) { message(size = 100, age = it.toULong()) } + waiting
        node.statements += messages
        needed.result = Result.success(waiting.body.expiry)

        assertEquals(FeedResult.NO_SPACE, publisher.publish(XLO, FIRST, basedOn = null))
        assertEquals(messages, node.statements)
    }

    @Test
    fun `nothing gives way when the needed statements are unknown`() = runTest {
        val messages = List(MAX_COUNT) { message(size = 100, age = MONTH - it.toULong()) }
        node.statements += messages
        needed.result = Result.failure(IllegalStateException("No network"))

        assertEquals(FeedResult.NO_SPACE, publisher.publish(XLO, FIRST, basedOn = null))
        assertEquals(messages, node.statements)
    }

    @Test
    fun `an account that may not write yet is not a full one`() = runTest {
        node.hasAllowance = false

        assertEquals(FeedResult.NO_ALLOWANCE, publisher.publish(XLO, FIRST, basedOn = null))
    }

    @Test
    fun `messages that leave too few bytes are kept too`() = runTest {
        val messages = List(5) { message(size = 10_000, age = it.toULong()) }
        node.statements += messages

        assertEquals(FeedResult.NO_SPACE, publisher.publish(XLO, ByteArray(8192), basedOn = null))
        assertEquals(messages, node.statements)
    }

    @Test
    fun `a new message pushes the feed out before any other message`() = runTest {
        publisher.publish(XLO, FIRST, basedOn = null)
        val messages = List(MAX_COUNT) { message(size = 100, age = it.toULong()) }

        messages.forEach { node.submitStatementOnce(it).getOrThrow() }

        assertEquals(messages.toSet(), node.statements.toSet())
    }

    @Test
    fun `a feed as high as a message is not followed`() = runTest {
        node.statements += statement(FIRST, StatementExpiry.createForCurrentTimestamp(), proof(VALID))

        assertEquals(FeedResult.NO_SPACE, publisher.publish(XLO, SECOND, basedOn = FIRST.blake2b256()))
        assertArrayEquals(FIRST, node.statements.single().body.data)
    }

    @Test
    fun `what others write under the topic is ignored`() = runTest {
        val expiry = StatementExpiry.createForCurrentTimestamp()
        val stranger = StatementStoreMessageProof(SignatureWrapper.Sr25519(VALID), ByteArray(32) { 9 })
        node.foreign += statement(FIRST, expiry, stranger)
        node.foreign += statement(FIRST, expiry, proof(FORGED))

        assertEquals(FeedResult.DONE, publisher.publish(XLO, SECOND, basedOn = null))
    }

    @Test
    fun `a feed that cannot be read is never overwritten`() = runTest {
        node.readable = false

        assertEquals(FeedResult.OFFLINE, publisher.publish(XLO, FIRST, basedOn = null))
        assertTrue(node.statements.isEmpty())
    }

    private fun message(size: Int, age: ULong) = Statement(
        proof = proof(VALID),
        body = Statement.Body(expiry = StatementExpiry.createForCurrentTimestamp() - age, data = ByteArray(size)),
    )

    private fun statement(data: ByteArray, expiry: ULong, proof: StatementStoreMessageProof): Statement {
        val topic = publicFeedTopic(XLO, ACCOUNT)
        return Statement(proof, Statement.Body(channel = topic, expiry = expiry, topic1 = topic, data = data))
    }

    /** One account on a node, with the rules of `plan_insert` in polkadot-sdk's statement store. */
    private class FakeNode : StatementStoreService {
        val statements = mutableListOf<Statement>()
        val foreign = mutableListOf<Statement>()
        var readable = true
        var hasAllowance = true

        override suspend fun submitStatementOnce(statement: Statement): Result<Unit> {
            if (!hasAllowance) return Result.failure(StatementSubmitError.NoAllowance())

            val replaced = statements.find { it.body.channel != null && it.body.channel.contentEquals(statement.body.channel) }
            if (replaced != null && statement.body.expiry <= replaced.body.expiry) {
                return Result.failure(StatementSubmitError.ChannelPriorityTooLow())
            }

            val kept = statements.filter { it !== replaced }.sortedBy { it.body.expiry }.toMutableList()
            while (kept.size + 1 > MAX_COUNT || kept.sumOf { it.body.data.size } + statement.body.data.size > MAX_SIZE) {
                if (kept.isEmpty() || kept.first().body.expiry >= statement.body.expiry) {
                    return Result.failure(StatementSubmitError.NoRoom())
                }
                kept.removeAt(0)
            }

            statements.retainAll(kept)
            statements += statement
            return Result.success(Unit)
        }

        override suspend fun fetchStatements(filter: TopicFilter): Result<List<Statement>> {
            if (!readable) return Result.failure(IllegalStateException("No network"))
            val topic = (filter as TopicFilter.MatchAll).topics.single()
            return Result.success((foreign + statements).filter { it.body.topic1.contentEquals(topic) })
        }

        override suspend fun submitStatement(statement: Statement): Result<Unit> = error("Retries for up to 20 seconds")

        override fun subscribeStatements(filter: TopicFilter): Flow<Result<StatementsPage>> = error("Not used")
    }

    private companion object {
        const val XLO = "app.xlo.android"
        const val MAX_COUNT = 15
        const val DAY = 86_400uL
        val MONTH = 30uL * DAY
        const val MAX_SIZE = 51_200
        val ACCOUNT = ByteArray(32) { 7 }.intoAccountId()
        val VALID = ByteArray(64) { 1 }
        val FORGED = ByteArray(64) { 2 }
        val FIRST = "first".encodeToByteArray()
        val SECOND = "second".encodeToByteArray()

        fun proof(signature: ByteArray) = StatementStoreMessageProof(SignatureWrapper.Sr25519(signature), ACCOUNT.value)
    }
}
