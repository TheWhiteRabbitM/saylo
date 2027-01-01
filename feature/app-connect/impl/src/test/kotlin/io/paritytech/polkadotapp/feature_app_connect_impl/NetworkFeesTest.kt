package io.paritytech.polkadotapp.feature_app_connect_impl

import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.paritytech.polkadotapp.chains.multiNetwork.KnownChains
import io.paritytech.polkadotapp.chains.multiNetwork.connection.RealChainConnectionRefCounter
import io.paritytech.polkadotapp.chains.network.binding.intoBalance
import io.paritytech.polkadotapp.common.data.storage.preferences.Preferences
import io.paritytech.polkadotapp.common.domain.model.AccountId
import io.paritytech.polkadotapp.common.domain.model.CurrentTimeContext
import io.paritytech.polkadotapp.common.domain.model.toDataByteArray
import io.paritytech.polkadotapp.common.domain.privacy.SayLoPrivacy
import io.paritytech.polkadotapp.common.domain.privacy.SayLoSessionMode
import io.paritytech.polkadotapp.common.utils.progressStallReport.StalenessReportCollector
import io.paritytech.polkadotapp.feature_account_api.data.repository.AccountRepository
import io.paritytech.polkadotapp.feature_app_connect_api.domain.AppPermission
import io.paritytech.polkadotapp.feature_app_connect_impl.domain.AppConnectInteractor
import io.paritytech.polkadotapp.feature_app_connect_impl.domain.AppRequestGate
import io.paritytech.polkadotapp.feature_app_connect_impl.domain.DailyFeeClaims
import io.paritytech.polkadotapp.feature_app_connect_impl.domain.FeedResult
import io.paritytech.polkadotapp.feature_app_connect_impl.domain.NetworkFeesInteractor
import io.paritytech.polkadotapp.feature_app_connect_impl.domain.NetworkFeesSponsor
import io.paritytech.polkadotapp.feature_balances_api.data.type.TokenBalanceTypeRegistry
import io.paritytech.polkadotapp.feature_people_api.domain.PeopleCheckMemberInRingUseCase
import io.paritytech.polkadotapp.feature_people_api.domain.PeopleCollection
import io.paritytech.polkadotapp.feature_people_api.domain.useCase.ActivePeopleCollectionUseCase
import io.paritytech.polkadotapp.feature_pgas_api.domain.OnExistingAllocationStrategy
import io.paritytech.polkadotapp.feature_pgas_api.domain.PgasChainAssetProvider
import io.paritytech.polkadotapp.feature_pgas_api.domain.PgasClaimError
import io.paritytech.polkadotapp.feature_pgas_api.domain.PgasClaimSpec
import io.paritytech.polkadotapp.feature_pgas_api.domain.PgasClaimer
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.time.Duration.Companion.hours
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalTime::class)
class NetworkFeesTest {
    private var now = Instant.fromEpochSeconds(1_800_000_000)
    private var permissions: Set<AppPermission>? = setOf(AppPermission.NETWORK_FEES)
    private val mode = MutableStateFlow(SayLoSessionMode.NORMAL)
    private var open = true
    private var balance = 0L
    private var saved: String? = null

    private val claimed = mutableListOf<Pair<AccountId, OnExistingAllocationStrategy>>()
    private var claimAnswer: suspend () -> Result<Unit> = { Result.success(Unit) }

    private val claimer = object : PgasClaimer {
        context(diagnostics: StalenessReportCollector)
        override suspend fun claim(destinationAccountId: AccountId, strategy: OnExistingAllocationStrategy): Result<Unit> {
            claimed += destinationAccountId to strategy
            return claimAnswer()
        }
    }
    private val ring = mockk<PeopleCheckMemberInRingUseCase> { coEvery { checkIncludes(any()) } returns Result.success(true) }
    private val preferences = mockk<Preferences> {
        every { getString(any()) } answers { saved }
        every { putString(any(), any()) } answers { saved = secondArg() }
    }
    private val gate = AppRequestGate(
        appConnect = mockk<AppConnectInteractor> { every { permissions(any()) } answers { permissions } },
        accountRepository = mockk<AccountRepository> { coEvery { areAccountsInitialized() } returns true },
        privacy = mockk<SayLoPrivacy> {
            every { mode } returns this@NetworkFeesTest.mode
            every { isOpenForOtherApps() } answers { open }
        },
    )
    private val interactor = NetworkFeesInteractor(
        gate = gate,
        sponsor = NetworkFeesSponsor(
            pgasClaimer = claimer,
            pgasClaimSpec = mockk<PgasClaimSpec> { coEvery { currentClaimAmount(any()) } returns 1000.toBigInteger().intoBalance() },
            pgasAssetProvider = mockk<PgasChainAssetProvider> { coEvery { asset() } returns mockk() },
            balanceTypes = mockk<TokenBalanceTypeRegistry> {
                every { typeFor(any()) } returns mockk {
                    coEvery { getBalance(any()) } answers { mockk { every { transferable } returns balance.toBigInteger().intoBalance() } }
                }
            },
            activePeopleCollection = mockk<ActivePeopleCollectionUseCase> {
                coEvery { fetchActivePeopleCollection() } returns Result.success(PeopleCollection.LitePeople)
            },
            checkMemberInRing = ring,
            dailyClaims = DailyFeeClaims(preferences, CurrentTimeContext { now }),
            connectionRefCounter = RealChainConnectionRefCounter(),
            knownChains = KnownChains(people = "people", assetHub = "hub", bulletIn = "bulletin", hydration = null),
        ),
    )

    @Test
    fun `an account with little left gets a claim`() = runTest {
        balance = 199

        assertEquals(FeedResult.DONE, ask())
        assertEquals(listOf(ACCOUNT.toDataByteArray() to OnExistingAllocationStrategy.INCREASE), claimed)
    }

    @Test
    fun `an account with enough is ready without a claim`() = runTest {
        balance = 200

        repeat(10) { assertEquals(FeedResult.DONE, ask()) }
        assertClaims(0)
    }

    @Test
    fun `an app without the permission gets nothing`() = runTest {
        permissions = null
        assertEquals(FeedResult.NOT_ALLOWED, ask())

        permissions = setOf(AppPermission.PUBLIC_FEED)
        assertEquals(FeedResult.NOT_ALLOWED, ask())
        assertClaims(0)
    }

    @Test
    fun `a wrong account is refused`() = runTest {
        assertEquals(FeedResult.INVALID, ask(account = null))
        assertEquals(FeedResult.INVALID, ask(account = ByteArray(20)))
        assertClaims(0)
    }

    @Test
    fun `nothing is claimed while SayLo is locked or under the panic PIN`() = runTest {
        open = false
        assertEquals(FeedResult.LOCKED, ask())

        mode.value = SayLoSessionMode.DECOY
        assertEquals(FeedResult.OFFLINE, ask())
        assertClaims(0)
    }

    @Test
    fun `each app has its own daily limit, also if it connects again`() = runTest {
        repeat(DailyFeeClaims.MAX_PER_APP) { assertEquals(FeedResult.DONE, ask()) }
        permissions = null
        ask()
        permissions = setOf(AppPermission.NETWORK_FEES)

        assertEquals(FeedResult.DAILY_LIMIT, ask())
        assertEquals(FeedResult.DONE, ask(app = "another.app"))
        assertClaims(DailyFeeClaims.MAX_PER_APP + 1)

        now += 24.hours
        assertEquals(FeedResult.DONE, ask())
    }

    @Test
    fun `a claim that does not report back counts for the limit`() = runTest {
        claimAnswer = { awaitCancellation() }

        repeat(DailyFeeClaims.MAX_PER_APP) { assertEquals(FeedResult.OFFLINE, ask()) }
        assertEquals(FeedResult.DAILY_LIMIT, ask())
    }

    @Test
    fun `who is not registered yet is not ready, and spends nothing`() = runTest {
        coEvery { ring.checkIncludes(any()) } returns Result.success(false)

        repeat(DailyFeeClaims.MAX_PER_APP + 1) { assertEquals(FeedResult.NOT_READY, ask()) }
        assertClaims(0)
    }

    @Test
    fun `a person without claims left is told apart from a network problem`() = runTest {
        claimAnswer = { Result.failure(PgasClaimError.NoAllocationAvailable(NoSuchElementException())) }
        assertEquals(FeedResult.DAILY_LIMIT, ask())

        claimAnswer = { Result.failure(PgasClaimError.NoAllocationAvailable(IllegalStateException())) }
        assertEquals(FeedResult.OFFLINE, ask())
    }

    private suspend fun ask(app: String = SENDLO, account: ByteArray? = ACCOUNT) = interactor.ensureFunded(app, account)

    private fun assertClaims(count: Int) = assertEquals(count, claimed.size)

    private companion object {
        const val SENDLO = "app.sendlo.android"
        val ACCOUNT = ByteArray(32) { 7 }
    }
}
