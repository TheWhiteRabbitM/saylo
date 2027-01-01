@file:OptIn(ExperimentalTime::class, ExperimentalCoroutinesApi::class)

package io.paritytech.polkadotapp.feature_statement_store_impl.domain.slotAllocator

import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.paritytech.polkadotapp.chains.multiNetwork.KnownChains
import io.paritytech.polkadotapp.chains.multiNetwork.connection.RealChainConnectionRefCounter
import io.paritytech.polkadotapp.common.domain.model.AccountId
import io.paritytech.polkadotapp.common.domain.model.toDataByteArray
import io.paritytech.polkadotapp.common.utils.CoroutineDispatchers
import io.paritytech.polkadotapp.feature_statement_store_api.domain.slotAllocator.SlotPriority
import io.paritytech.polkadotapp.feature_statement_store_impl.data.repository.StatementStoreSlotAllocationRecord
import io.paritytech.polkadotapp.feature_statement_store_impl.data.repository.StatementStoreSlotAllocationRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.testTimeSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

private const val CHATS = 20

class StatementStoreSlotBackgroundRenewalTest {
    private val chats = (1..CHATS).map { account(it) }
    private val stale = chats.toMutableList()
    private val renewedAt = mutableListOf<Long>()
    private val lock = StatementStoreSlotRenewalLock()
    private var unreachable: AccountId? = null
    private lateinit var background: StatementStoreSlotBackgroundRenewal

    @Test
    fun `all slots are renewed, apart from each other`() = runTest {
        background = createRenewal()

        val outcomes = chats.map { chat -> async { background.awaitRenewed(chat) } }.awaitAll()

        assertTrue(outcomes.all { it.isSuccess })
        assertEquals(CHATS, renewedAt.size)
        renewedAt.zipWithNext { before, after ->
            assertTrue(after - before in StatementStoreSlotRenewalPace.MIN_GAP.inWholeMilliseconds..StatementStoreSlotRenewalPace.MAX_GAP.inWholeMilliseconds)
        }
    }

    @Test
    fun `who needs a slot now does not wait for the others`() = runTest {
        background = createRenewal()
        background.start()
        runCurrent()

        lock.withLock { assertEquals(0, currentTime) }

        assertEquals(1, renewedAt.size)
        advanceUntilIdle()
        assertTrue(stale.isEmpty())
    }

    @Test
    fun `a slot that cannot be sent does not stop the others, and is tried once`() = runTest {
        background = createRenewal()
        unreachable = chats[3]

        val others = (chats - chats[3]).map { chat -> async { background.awaitRenewed(chat) } }
        val failed = background.awaitRenewed(chats[3])

        assertTrue(failed.isFailure)
        assertTrue(others.awaitAll().all { it.isSuccess })
        assertEquals(listOf(chats[3]), stale)
    }

    @Test
    fun `without a slot to renew there is nothing to wait for`() = runTest {
        background = createRenewal()
        stale.clear()

        assertTrue(background.awaitRenewed(chats[0]).isSuccess)
        assertEquals(0, currentTime)
        assertTrue(renewedAt.isEmpty())
    }

    @Test
    fun `only one renewal runs at a time`() = runTest {
        background = createRenewal()

        assertSame(background.start(), background.start())
        advanceUntilIdle()
    }

    private fun TestScope.createRenewal(): StatementStoreSlotBackgroundRenewal {
        val pace = StatementStoreSlotRenewalPace(testTimeSource)
        val dispatcher = StandardTestDispatcher(testScheduler)
        val repository = mockk<StatementStoreSlotAllocationRepository> {
            coEvery { staleRows(any(), any()) } answers { stale.map(::row) }
        }
        val renewer = object : StatementStoreSlotRenewer {
            override suspend fun renew(context: AllocateContext, priorityAccount: AccountId?): Result<Unit> = error("Not used")

            override suspend fun renewFor(context: AllocateContext, account: AccountId): Result<Unit> = error("Not used")

            override suspend fun renewNext(context: AllocateContext, except: Set<Long>): Result<RenewalTurn> {
                val next = stale.map(::row).firstOrNull { it.id !in except } ?: return Result.success(RenewalTurn.Done)
                pace.onSubmitted()

                return if (next.accountId == unreachable) {
                    Result.success(RenewalTurn.NotSent(next.id, IllegalStateException("no network")))
                } else {
                    stale.remove(next.accountId)
                    renewedAt += currentTime
                    Result.success(RenewalTurn.Sent)
                }
            }
        }

        return StatementStoreSlotBackgroundRenewal(
            renewer = renewer,
            contextResolver = mockk { coEvery { resolve() } returns Result.success(AllocateContext(mockk(), emptyList(), period = 2u)) },
            renewalLock = lock,
            pace = pace,
            allocationRepository = repository,
            currentPeriodProvider = { 2u },
            chainConnectionRefCounter = RealChainConnectionRefCounter(),
            knownChains = KnownChains(people = "people", assetHub = "hub", bulletIn = "bulletin", hydration = null),
            dispatchers = mockk<CoroutineDispatchers> { every { io } returns dispatcher },
        )
    }

    private fun account(number: Int): AccountId = byteArrayOf(number.toByte()).toDataByteArray()

    private fun row(accountId: AccountId) = StatementStoreSlotAllocationRecord(
        id = chats.indexOf(accountId).toLong(),
        accountId = accountId,
        seq = 0u,
        latestRenewedPeriod = 1u,
        since = Instant.fromEpochSeconds(0),
        priority = SlotPriority.Critical,
    )
}
