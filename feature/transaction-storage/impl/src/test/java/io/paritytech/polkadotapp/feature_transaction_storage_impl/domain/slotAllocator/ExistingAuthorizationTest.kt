package io.paritytech.polkadotapp.feature_transaction_storage_impl.domain.slotAllocator

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.paritytech.polkadotapp.chains.multiNetwork.KnownChains
import io.paritytech.polkadotapp.chains.multiNetwork.connection.RealChainConnectionRefCounter
import io.paritytech.polkadotapp.chains.network.binding.BlockNumber
import io.paritytech.polkadotapp.common.domain.model.toDataByteArray
import io.paritytech.polkadotapp.common.utils.progressStallReport.StalenessReportCollector
import io.paritytech.polkadotapp.feature_people_api.domain.PeopleCollection
import io.paritytech.polkadotapp.feature_people_api.domain.useCase.ActivePeopleCollectionUseCase
import io.paritytech.polkadotapp.feature_transaction_storage_api.domain.TransactionStorageRepository
import io.paritytech.polkadotapp.feature_transaction_storage_api.domain.model.TransactionStorageAuthorization
import io.paritytech.polkadotapp.feature_transaction_storage_api.domain.model.TransactionStorageExtent
import io.paritytech.polkadotapp.feature_transaction_storage_api.domain.model.TransactionStorageExtentExtra
import io.paritytech.polkadotapp.feature_transaction_storage_api.domain.model.isGrantedAfter
import io.paritytech.polkadotapp.feature_transaction_storage_api.domain.slotAllocator.OnExistingAllocationStrategy
import io.paritytech.polkadotapp.feature_transaction_storage_impl.data.repository.LongTermStorageSlotRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

class ExistingAuthorizationTest {
    private val target = ByteArray(32) { 1 }.toDataByteArray()
    private val storage = mockk<TransactionStorageRepository> {
        coEvery { getAuthorization(any(), any(), any()) } returns Result.success(authorization(allowance = 10, until = 100))
    }

    // Reaching the claims is enough to know that a new one was asked for.
    private val claims = mockk<LongTermStorageSlotRepository> {
        coEvery { periodDurationSeconds(any()) } returns 100u
        coEvery { maxClaimsPerPeriod() } returns Result.failure(IllegalStateException("No claims in this test"))
    }

    private val allocator = RealTransactionStorageSlotAllocator(
        chainRegistry = mockk(relaxed = true),
        knownChains = KnownChains(people = "people", assetHub = "hub", bulletIn = "bulletin", hydration = null),
        extrinsicService = mockk(),
        transactionStorageOrigins = mockk(),
        longTermStorageSlotRepository = claims,
        transactionStorageRepository = storage,
        bandersnatchKeyResolver = mockk(),
        activePeopleCollectionUseCase = mockk<ActivePeopleCollectionUseCase> {
            coEvery { fetchActivePeopleCollection() } returns Result.success(PeopleCollection.LitePeople)
        },
        chainConnectionRefCounter = RealChainConnectionRefCounter(),
        dotNsTldProvider = mockk(),
    )

    @Test
    fun `an active authorization is used again`() = runTest {
        coEvery { storage.canAccountPromote(any(), any()) } returns Result.success(true)

        assertTrue(allocate().isSuccess)
        coVerify(exactly = 0) { claims.maxClaimsPerPeriod() }
    }

    @Test
    fun `an expired authorization is claimed again`() = runTest {
        coEvery { storage.canAccountPromote(any(), any()) } returns Result.success(false)

        allocate()

        coVerify(exactly = 1) { claims.maxClaimsPerPeriod() }
    }

    @Test
    fun `a new authorization is recognized even when its allowance is the same as before`() {
        val expired = authorization(allowance = 10, until = 100)

        assertFalse(expired.isGrantedAfter(expired))
        assertTrue(authorization(allowance = 10, until = 200).isGrantedAfter(expired))
        assertTrue(authorization(allowance = 20, until = 100).isGrantedAfter(expired))
        assertTrue(expired.isGrantedAfter(null))
    }

    private suspend fun allocate(): Result<Unit> = with(StalenessReportCollector.NoOp) {
        allocator.allocate(target, OnExistingAllocationStrategy.IGNORE)
    }

    private fun authorization(allowance: Long, until: Long) = TransactionStorageAuthorization(
        extent = TransactionStorageExtent(
            transactions = BigInteger.ZERO,
            transactionsAllowance = BigInteger.valueOf(allowance),
            bytes = BigInteger.ZERO,
            extra = TransactionStorageExtentExtra(bytesPermanent = BigInteger.ZERO),
            bytesAllowance = BigInteger.valueOf(100_000),
        ),
        expiration = BlockNumber(BigInteger.valueOf(until)),
    )
}
