package io.paritytech.polkadotapp.feature_statement_store_impl.data

import io.paritytech.polkadotapp.feature_statement_store_api.data.Statement
import io.paritytech.polkadotapp.feature_statement_store_api.data.StatementsPage
import io.paritytech.polkadotapp.feature_statement_store_api.data.models.StatementStoreMessageProof
import io.novasama.substrate_sdk_android.encrypt.SignatureWrapper
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class StatementReplayTest {
    @Test
    fun `statements arriving after the empty page come before the end`() = runTest {
        val received = receivedUntilComplete {
            emit(page(0))
            delay(1_500)
            emit(page(2))
            delay(300)
            emit(page(1))
            awaitCancellation()
        }

        assertEquals(3, received)
        assertTrue(currentTime < 3_000)
    }

    @Test
    fun `a topic nobody wrote to ends empty`() = runTest {
        assertEquals(0, receivedUntilComplete { emit(page(0)); awaitCancellation() })
    }

    @Test
    fun `a busy topic does not delay the end forever`() = runTest {
        receivedUntilComplete {
            emit(page(0))
            while (true) {
                delay(200)
                emit(page(1))
            }
        }

        assertTrue(currentTime <= 10_000)
    }

    private suspend fun receivedUntilComplete(pages: suspend FlowCollector<Result<StatementsPage>>.() -> Unit): Int {
        var received = 0
        flow(pages).completedByReplay()
            .onEach { page -> page.onSuccess { received += it.statements.size } }
            .first { page -> page.getOrNull()?.isComplete == true }
        return received
    }

    private fun page(size: Int) = Result.success(StatementsPage(List(size) { statement() }, isComplete = true))

    private fun statement() = Statement(
        proof = StatementStoreMessageProof(SignatureWrapper.Sr25519(ByteArray(64)), ByteArray(32)),
        body = Statement.Body(expiry = 1u, data = byteArrayOf(1)),
    )
}
