package io.paritytech.polkadotapp.feature_statement_store_impl.data.models.response

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Test

class SubmitStatementResultTest {
    @Test
    fun `a statement without topics is refused for good`() = assertFatal("invalid", "noTopics", "Invalid(NoTopics)")

    @Test
    fun `reasons added by newer nodes do not break the answer`() {
        assertFatal("invalid", "somethingNew", "Invalid(Unknown)")
        assertFatal("rejected", "somethingNew", "Rejected(Unknown)")
    }

    @Test
    fun `a statement a light client could not check is sent again`() {
        val result = SubmitStatementResult.parse(Gson(), mapOf("status" to "unknown", "reason" to "allowanceUnavailable"))

        assertEquals(SubmitStatementOutcome.RETRIABLE_FAILURE, result.determineOutcome())
    }

    private fun assertFatal(status: String, reason: String, expected: String) {
        val result = SubmitStatementResult.parse(Gson(), mapOf("status" to status, "reason" to reason))

        assertEquals(expected, result.toString())
        assertEquals(SubmitStatementOutcome.FATAL_FAILURE, result.determineOutcome())
    }
}
