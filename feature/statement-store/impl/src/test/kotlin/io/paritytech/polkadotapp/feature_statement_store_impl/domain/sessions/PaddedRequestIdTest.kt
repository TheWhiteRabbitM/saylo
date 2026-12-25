package io.paritytech.polkadotapp.feature_statement_store_impl.domain.sessions

import io.novasama.substrate_sdk_android.koltinx_serialization_scale.binary.BinaryScale
import io.novasama.substrate_sdk_android.koltinx_serialization_scale.binary.decodeFromByteArray
import io.novasama.substrate_sdk_android.koltinx_serialization_scale.binary.encodeToByteArray
import io.paritytech.polkadotapp.feature_statement_store_impl.data.models.scale.StructuredStatementData
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val MAX_SIZE = 50_000L
private const val UUID_LENGTH = 36
private val SIZES = setOf(512, 1024, 2048, 4096)

class PaddedRequestIdTest {
    @Test
    fun `every request up to the largest size gets one of the fixed sizes`() {
        for (length in 1..4000) {
            assertTrue("message of $length bytes", encodedSize(length) in SIZES)
        }
    }

    @Test
    fun `short and long texts look the same`() {
        assertEquals(encodedSize(2), encodedSize(400))
    }

    @Test
    fun `the padded request is still read as the same request`() {
        val messages = listOf(ByteArray(10) { 1 }, ByteArray(70) { 2 })
        val id = PaddedRequestId.generate(messages, MAX_SIZE)

        val encoded = BinaryScale.encodeToByteArray<StructuredStatementData.Single>(StructuredStatementData.Request(id, messages))
        val decoded = BinaryScale.decodeFromByteArray<StructuredStatementData>(encoded) as StructuredStatementData.Request

        assertEquals(id, decoded.requestId)
        assertEquals(2, decoded.messages.size)
        assertArrayEquals(messages[1], decoded.messages[1])
    }

    @Test
    fun `large requests and tight limits are left unpadded`() {
        assertEquals(UUID_LENGTH, PaddedRequestId.generate(listOf(ByteArray(5000)), MAX_SIZE).length)
        assertEquals(UUID_LENGTH, PaddedRequestId.generate(listOf(ByteArray(50)), maxSize = 100).length)
    }

    @Test
    fun `ids stay unique`() {
        val messages = listOf(ByteArray(10))
        assertNotEquals(PaddedRequestId.generate(messages, MAX_SIZE), PaddedRequestId.generate(messages, MAX_SIZE))
    }

    private fun encodedSize(messageLength: Int): Int {
        val messages = listOf(ByteArray(messageLength))
        val id = PaddedRequestId.generate(messages, MAX_SIZE)
        return BinaryScale.encodeToByteArray(StructuredStatementData.Request(id, messages)).size
    }
}
