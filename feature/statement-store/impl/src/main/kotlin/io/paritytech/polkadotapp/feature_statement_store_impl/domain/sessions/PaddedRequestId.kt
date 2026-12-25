package io.paritytech.polkadotapp.feature_statement_store_impl.domain.sessions

import io.novasama.substrate_sdk_android.koltinx_serialization_scale.binary.BinaryScale
import io.novasama.substrate_sdk_android.koltinx_serialization_scale.binary.encodeToByteArray
import io.paritytech.polkadotapp.feature_statement_store_api.domain.RequestId
import io.paritytech.polkadotapp.feature_statement_store_api.domain.models.EncodedMessage
import io.paritytech.polkadotapp.feature_statement_store_impl.data.models.scale.StructuredStatementData
import java.util.UUID

/**
 * SayLo: a request id long enough to bring the encoded request to one of a few fixed sizes, so the size of a
 * statement on the public store says little about the message in it.
 *
 * The id is an opaque string to every client, which only echoes it back in its response, so a padded request stays
 * valid for apps that know nothing about padding. The echo is also why large requests are left alone: the padding
 * would use up the peer's allowance too.
 */
internal object PaddedRequestId {
    private val SIZES = listOf(512, 1024, 2048, 4096)
    private const val PADDING_CHAR = '0'

    // An id of 64 to 16383 characters has a 2-byte length prefix, a plain UUID (36 characters) a 1-byte one.
    private const val EXTRA_PREFIX_BYTE = 1
    private const val MIN_PADDING = 64 - 36

    fun generate(messages: List<EncodedMessage>, maxSize: Long): RequestId {
        val uuid = UUID.randomUUID().toString()
        val unpaddedSize = BinaryScale.encodeToByteArray(StructuredStatementData.Request(uuid, messages)).size
        val padding = SIZES.asSequence()
            .filter { it <= maxSize }
            .map { it - unpaddedSize - EXTRA_PREFIX_BYTE }
            .firstOrNull { it >= MIN_PADDING }
            ?: return uuid

        return uuid + PADDING_CHAR.toString().repeat(padding)
    }
}
