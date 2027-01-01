package io.paritytech.polkadotapp.feature_app_connect_impl

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.novasama.substrate_sdk_android.encrypt.keypair.substrate.Sr25519Keypair
import io.paritytech.polkadotapp.chains.multiNetwork.KnownChains
import io.paritytech.polkadotapp.chains.multiNetwork.connection.RealChainConnectionRefCounter
import io.paritytech.polkadotapp.common.domain.model.AccountId
import io.paritytech.polkadotapp.common.domain.model.EncodedPrivateKey
import io.paritytech.polkadotapp.common.utils.progressStallReport.StalenessReportCollector
import io.paritytech.polkadotapp.common.utils.progressStallReport.markRegion
import io.paritytech.polkadotapp.feature_account_api.domain.model.MetaAccount
import io.paritytech.polkadotapp.feature_account_api.domain.usecase.AccountDerivationUseCase
import io.paritytech.polkadotapp.feature_app_connect_impl.domain.FeedResult
import io.paritytech.polkadotapp.feature_app_connect_impl.domain.MediaResult
import io.paritytech.polkadotapp.feature_app_connect_impl.domain.PublicMediaStore
import io.paritytech.polkadotapp.feature_transaction_storage_api.domain.TransactionStorageRepository
import io.paritytech.polkadotapp.feature_transaction_storage_api.domain.TransactionStorageService
import io.paritytech.polkadotapp.feature_transaction_storage_api.domain.model.TransactionStorageAuthorization
import io.paritytech.polkadotapp.feature_transaction_storage_api.domain.slotAllocator.OnExistingAllocationStrategy
import io.paritytech.polkadotapp.feature_transaction_storage_api.domain.slotAllocator.TransactionStorageSlotAllocationError
import io.paritytech.polkadotapp.feature_transaction_storage_api.domain.slotAllocator.TransactionStorageSlotAllocator
import io.paritytech.polkadotapp.feature_transactions.api.data.origins.SignedOrigins
import io.paritytech.polkadotapp.feature_transactions.api.domain.model.TransactionOrigin
import io.paritytech.polkadotapp.feature_transactions.api.domain.model.TransactionSignerSource
import java.math.BigInteger
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PublicMediaStoreTest {
    private val paths = mutableListOf<String>()
    private var allocation: Result<Unit> = Result.success(Unit)
    private var usedTransactions: Long? = null
    private var renewedBytes = 0L
    private var hangs = false

    private val derivation = mockk<AccountDerivationUseCase> {
        coEvery { deriveKeypair(capture(paths)) } returns Result.success(Sr25519Keypair(ByteArray(32), ByteArray(32) { 1 }, ByteArray(32)))
    }
    private val allocator = object : TransactionStorageSlotAllocator {
        context(diagnostics: StalenessReportCollector)
        override suspend fun allocate(target: AccountId, strategy: OnExistingAllocationStrategy): Result<Unit> = error("Not used")

        context(diagnostics: StalenessReportCollector)
        override suspend fun ensureCanSubmit(target: AccountId, sparing: Boolean): Result<Unit> {
            check(sparing) { "Public images must leave claims to the chats" }
            diagnostics.markRegion(0, "group") { if (hangs) awaitCancellation() }
            return allocation
        }
    }
    private val repository = mockk<TransactionStorageRepository> {
        coEvery { canAccountPromote(any(), any()) } answers { Result.success(usedTransactions != null) }
        coEvery { getAuthorization(any(), any(), any()) } answers {
            Result.success(mockk<TransactionStorageAuthorization> {
                every { extent.transactions } returns BigInteger.valueOf(usedTransactions ?: 0)
                every { extent.extra.bytesPermanent } returns BigInteger.valueOf(renewedBytes)
            })
        }
    }
    private val service = mockk<TransactionStorageService> {
        coEvery { store(any(), any()) } returns Result.success("0x")
        coEvery { renew(any(), any()) } returns Result.success(Unit)
    }
    private val origins = object : SignedOrigins {
        override suspend fun wallet(): TransactionOrigin = error("Must not be signed by the main account")

        override suspend fun candidate(): TransactionOrigin = error("Must not be signed by the candidate account")

        override fun signedOrigin(metaAccount: MetaAccount): TransactionOrigin = error("Must not be signed by an account of the user")

        override fun signedTransactionSourceSr25519PrivateKey(privateKey: EncodedPrivateKey): Result<TransactionSignerSource.Signed> =
            Result.success(mockk())
    }
    private val chains = KnownChains(people = "people", assetHub = "hub", bulletIn = "bulletin", hydration = null)
    private val store = PublicMediaStore(derivation, allocator, repository, service, origins, RealChainConnectionRefCounter(), chains)

    @Test
    fun `an image is stored as it is`() = runTest {
        assertEquals(FeedResult.DONE, store.store(XLO, IMAGE).result)
        coVerify(exactly = 1) { service.store(IMAGE, any()) }
    }

    @Test
    fun `an image that is already there is not paid twice`() = runTest {
        usedTransactions = 1

        assertEquals(FeedResult.DONE, store.store(XLO, IMAGE).result)
        coVerify(exactly = 0) { service.store(any(), any()) }
    }

    @Test
    fun `an image is renewed once, also by a retry that finds it there`() = runTest {
        store.store(XLO, IMAGE)
        coVerify(exactly = 1) { service.renew(IMAGE, any()) }

        usedTransactions = 1
        store.store(XLO, IMAGE)
        coVerify(exactly = 2) { service.renew(IMAGE, any()) }

        usedTransactions = 2
        renewedBytes = IMAGE.size.toLong()
        store.store(XLO, IMAGE)
        coVerify(exactly = 2) { service.renew(any(), any()) }
    }

    @Test
    fun `an image that is not renewed is stored all the same`() = runTest {
        coEvery { service.renew(any(), any()) } returns Result.failure(IllegalStateException())
        assertEquals(MediaResult(FeedResult.DONE, null), store.store(XLO, IMAGE))

        coEvery { service.renew(any(), any()) } coAnswers { awaitCancellation() }
        assertEquals(MediaResult(FeedResult.DONE, null), store.store(XLO, IMAGE))
    }

    @Test
    fun `an image too large to be renewed is only stored`() = runTest {
        val large = ByteArray(100 * 1024 + 1)

        assertEquals(FeedResult.DONE, store.store(XLO, large).result)
        coVerify(exactly = 0) { service.renew(any(), any()) }
    }

    @Test
    fun `without a claim to spare nothing is sent`() = runTest {
        allocation = Result.failure(TransactionStorageSlotAllocationError.NoFreeClaim())
        assertEquals(FeedResult.NO_SPACE, store.store(XLO, IMAGE).result)

        allocation = Result.failure(TransactionStorageSlotAllocationError.Unknown(IllegalStateException()))
        assertEquals(FeedResult.OFFLINE, store.store(XLO, IMAGE).result)
        coVerify(exactly = 0) { service.store(any(), any()) }
    }

    @Test
    fun `a retry uses the same account and another image or app a new one`() = runTest {
        usedTransactions = 1
        store.store(XLO, IMAGE)
        store.store(XLO, IMAGE)
        store.store(XLO, byteArrayOf(9))
        store.store("another.app", IMAGE)

        assertEquals(paths[0], paths[1])
        assertEquals(3, paths.toSet().size)
    }

    @Test
    fun `a failure says where it stopped and the innermost reason`() = runTest {
        allocation = Result.failure(TransactionStorageSlotAllocationError.Unknown(IllegalStateException("outer", IllegalArgumentException("Bad proof"))))
        assertEquals(MediaResult(FeedResult.OFFLINE, "claim/group: IllegalArgumentException: Bad proof"), store.store(XLO, IMAGE))

        allocation = Result.success(Unit)
        coEvery { service.store(any(), any()) } returns Result.failure(IllegalStateException())
        assertEquals("store: IllegalStateException", store.store(XLO, IMAGE).detail)
    }

    @Test
    fun `an upload that never ends says where it was`() = runTest {
        hangs = true

        assertEquals(MediaResult(FeedResult.OFFLINE, "claim/group: timed out"), store.store(XLO, IMAGE))
    }

    @Test
    fun `the reason never carries keys accounts or paths`() = runTest {
        val secret = "0x" + "ab".repeat(32)
        val address = "15oF4uVJwmo4TdGW7VfQxNLavjCXviqxT9S1MgbjMNHr6Sp5"
        val message = "No $secret of $address in /data/user/0/app/files at wss://node.example:443 " + "x ".repeat(200)
        allocation = Result.failure(IllegalStateException(message))
        val detail = requireNotNull(store.store(XLO, IMAGE).detail)

        assertTrue(detail.startsWith("claim/group: IllegalStateException: No *** of *** in *** at *** x"))
        assertEquals(200, detail.length)

        coEvery { derivation.deriveKeypair(any()) } returns Result.failure(IllegalStateException("some secret words"))
        assertEquals("keys: IllegalStateException", store.store(XLO, IMAGE).detail)
    }

    private companion object {
        const val XLO = "app.xlo.android"
        val IMAGE = byteArrayOf(1, 2, 3)
    }
}
