package io.paritytech.polkadotapp.feature_sso_impl

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.paritytech.polkadotapp.feature_account_api.domain.model.MetaAccount
import io.paritytech.polkadotapp.feature_sso_impl.data.RealSsoHandshakeRepository
import io.paritytech.polkadotapp.feature_statement_store_api.data.Statement
import io.paritytech.polkadotapp.feature_statement_store_api.data.StatementStoreService
import io.paritytech.polkadotapp.feature_statement_store_api.data.StatementSubmitError
import io.paritytech.polkadotapp.feature_statement_store_api.domain.StatementStoreMessageProver
import io.paritytech.polkadotapp.feature_statement_store_api.domain.models.StatementExpiry
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertTrue
import org.junit.Test

class SsoHandshakeRepositoryTest {
    private val account = mockk<MetaAccount>()
    private val prover = mockk<StatementStoreMessageProver> { coEvery { generateMessageProof(any()) } returns mockk() }
    private val provers = mockk<StatementStoreMessageProver.Factory> { every { createKeyPairProver(account) } returns prover }
    private val service = mockk<StatementStoreService>()
    private val repository = RealSsoHandshakeRepository(service, provers)
    private val topic = ByteArray(32) { 1 }
    private val answer = Statement.Body(
        channel = topic,
        expiry = StatementExpiry.createForCurrentTimestamp(),
        topic1 = topic,
        data = ByteArray(8),
    )

    @Test
    fun `an answer leaves the account by itself`() = runTest {
        coEvery { service.submitStatementOnce(any()) } returns Result.success(Unit)

        assertTrue(repository.submitHandshakeAnswer(answer, account).isSuccess)
        coVerify { service.submitStatementOnce(match { it.body.expiry < StatementExpiry.createDefault() && it.body.topic1 === topic }) }
        coVerify(exactly = 0) { service.submitStatement(any()) }
    }

    @Test
    fun `a full account still gets its answer through`() = runTest {
        coEvery { service.submitStatementOnce(any()) } returns Result.failure(StatementSubmitError.NoRoom())
        coEvery { service.submitStatement(any()) } returns Result.success(Unit)

        assertTrue(repository.submitHandshakeAnswer(answer, account).isSuccess)
        coVerify { service.submitStatement(match { it.body.expiry == answer.expiry }) }
    }
}
