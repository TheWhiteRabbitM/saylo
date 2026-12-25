package io.paritytech.polkadotapp.feature_chats_impl.domain.drop

import io.paritytech.polkadotapp.common.data.encryption.MessageEncryption
import io.paritytech.polkadotapp.common.data.encryption.chaCha20Poly1305
import io.paritytech.polkadotapp.common.data.encryption.stretchPhrase
import io.paritytech.polkadotapp.common.domain.model.AeadKey
import java.nio.ByteBuffer

const val SECRET_DROP_WORDS = 6
const val SECRET_DROP_MAX_CHARS = 500

class SecretDropMessage(val text: String, val leftAtSeconds: Long)

/** Where a drop is found and how it is opened, both derived from the phrase alone. */
class SecretDropKeys(val topic: ByteArray, private val key: AeadKey) {
    fun seal(message: SecretDropMessage): ByteArray = cipher().encrypt(SecretDropCodec.encode(message))

    /** Null when the data was not sealed with this phrase. */
    fun open(sealed: ByteArray): SecretDropMessage? = runCatching {
        SecretDropCodec.decode(cipher().decrypt(sealed))
    }.getOrNull()

    private fun cipher() = MessageEncryption.chaCha20Poly1305(key)
}

object SecretDropCodec {
    private const val VERSION: Byte = 1
    private const val HEADER_BYTES = 1 + Long.SIZE_BYTES + Short.SIZE_BYTES

    // Every drop has the same size, so its length says nothing about the message.
    private const val BLOCK_BYTES = 2048
    private val SALT = "saylo-secret-drop-v1".encodeToByteArray()

    /** @return the words in canonical form, or null if there are not exactly [SECRET_DROP_WORDS]. */
    fun normalizePhrase(input: String): String? {
        val words = input.lowercase().split(Regex("[^\\p{L}]+")).filter { it.isNotEmpty() }
        return words.takeIf { it.size == SECRET_DROP_WORDS }?.joinToString(" ")
    }

    /** Slow on purpose: call it off the main thread. */
    fun deriveKeys(normalizedPhrase: String): SecretDropKeys {
        val output = stretchPhrase(normalizedPhrase.encodeToByteArray(), SALT, outputSize = 64)
        return SecretDropKeys(
            topic = output.copyOfRange(0, 32),
            key = AeadKey.fromDerivedBytes(output.copyOfRange(32, 64)),
        )
    }

    fun encode(message: SecretDropMessage): ByteArray {
        val text = message.text.encodeToByteArray()
        require(text.size <= BLOCK_BYTES - HEADER_BYTES) { "Drop text too long: ${text.size} bytes" }

        return ByteBuffer.allocate(BLOCK_BYTES)
            .put(VERSION)
            .putLong(message.leftAtSeconds)
            .putShort(text.size.toShort())
            .put(text)
            .array()
    }

    fun decode(block: ByteArray): SecretDropMessage {
        val buffer = ByteBuffer.wrap(block)
        require(buffer.get() == VERSION) { "Unknown drop version" }
        val leftAt = buffer.getLong()
        val size = buffer.getShort().toInt()
        require(size in 0..buffer.remaining()) { "Bad drop length" }
        val text = ByteArray(size).also { buffer.get(it) }

        return SecretDropMessage(text.decodeToString(), leftAt)
    }
}
