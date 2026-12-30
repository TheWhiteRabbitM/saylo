package io.paritytech.polkadotapp.feature_people_impl.domain.useCase

import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.paritytech.polkadotapp.chains.multiNetwork.KnownChains
import io.paritytech.polkadotapp.common.data.cache.CacheableDataConsistency
import io.paritytech.polkadotapp.common.domain.model.DataByteArray
import io.paritytech.polkadotapp.common.domain.model.toDataByteArray
import io.paritytech.polkadotapp.feature_account_api.data.repository.AccountRepository
import io.paritytech.polkadotapp.feature_account_api.data.storage.accountSecrets.BandersnatchSecretsStorage
import io.paritytech.polkadotapp.feature_account_api.data.storage.accountSecrets.getMemberKey
import io.paritytech.polkadotapp.feature_members_api.data.model.RingCollectionId
import io.paritytech.polkadotapp.feature_members_api.data.model.RingIndex
import io.paritytech.polkadotapp.feature_members_api.data.model.RingPosition
import io.paritytech.polkadotapp.feature_members_api.data.repository.MembersRepository
import io.paritytech.polkadotapp.feature_people_api.domain.PEOPLE
import io.paritytech.polkadotapp.feature_people_api.domain.PeopleCollection
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.math.BigInteger
import kotlin.time.Duration.Companion.minutes

class RealActivePeopleCollectionUseCaseTest {
    private val key = ByteArray(32).toDataByteArray()
    private val record = RingCollectionId.PEOPLE to key
    private val members = mockk<MembersRepository> {
        // A phone where the sync never saved the record: the local copy never answers.
        every { subscribeMembers(CHAIN, listOf(record), CacheableDataConsistency.CAN_BE_STALE) } returns flow { awaitCancellation() }
    }
    private val secrets = mockk<BandersnatchSecretsStorage>()
    private val accounts = mockk<AccountRepository> {
        coEvery { getAccountByPurpose(any()) } returns mockk { every { id } returns 1L }
    }
    private val chains = KnownChains(people = CHAIN, assetHub = "hub", bulletIn = "bulletin", hydration = null)
    private val useCase = RealActivePeopleCollectionUseCase(
        RealPersonStatusUseCase(members, mockk { coEvery { getChain(CHAIN) } returns mockk { every { id } returns CHAIN } }, chains, accounts, secrets)
    )

    @Before
    fun setUp() {
        mockkStatic("io.paritytech.polkadotapp.feature_account_api.data.storage.accountSecrets.BandersnatchSecretsStorageKt")
        coEvery { secrets.getMemberKey(1L) } returns key
    }

    @After
    fun tearDown() = unmockkAll()

    @Test
    fun `the saved copy never answers on a phone that never synced`() = runTest {
        assertNull(withTimeoutOrNull(10.minutes) { useCase.getActivePeopleCollection() })
    }

    @Test
    fun `the chain answers even if nothing was ever saved`() = runTest {
        chainSays(Result.success(mapOf(record to null)))
        assertEquals(PeopleCollection.LitePeople, useCase.fetchActivePeopleCollection().getOrThrow())

        chainSays(Result.success(mapOf(record to RingPosition.Included(ringIndex = RingIndex(BigInteger.ZERO), ringPage = 0, ringPosition = 0))))
        assertEquals(PeopleCollection.People, useCase.fetchActivePeopleCollection().getOrThrow())
    }

    @Test
    fun `without an answer from the chain no group is assumed`() = runTest {
        chainSays(Result.failure(IllegalStateException()))
        assertTrue(useCase.fetchActivePeopleCollection().isFailure)

        coEvery { members.fetchMembers(any(), any(), any(), any()) } coAnswers { awaitCancellation() }
        assertTrue(useCase.fetchActivePeopleCollection().exceptionOrNull() is IOException)
    }

    private fun chainSays(answer: Result<Map<Pair<RingCollectionId, DataByteArray>, RingPosition?>>) {
        coEvery { members.fetchMembers(CHAIN, listOf(record), CacheableDataConsistency.CONSISTENT_WITH_REMOTE, null) } returns answer
    }

    private companion object {
        const val CHAIN = "people"
    }
}
