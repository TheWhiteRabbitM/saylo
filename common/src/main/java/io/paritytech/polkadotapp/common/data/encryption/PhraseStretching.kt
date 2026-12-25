package io.paritytech.polkadotapp.common.data.encryption

import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters

private const val MEMORY_KIB = 32 * 1024
private const val ITERATIONS = 3

/** Argon2id: deliberately slow, so guessing phrases against public data is expensive. Changing any value breaks old phrases. */
fun stretchPhrase(phrase: ByteArray, salt: ByteArray, outputSize: Int): ByteArray {
    val parameters = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
        .withVersion(Argon2Parameters.ARGON2_VERSION_13)
        .withMemoryAsKB(MEMORY_KIB)
        .withIterations(ITERATIONS)
        .withParallelism(1)
        .withSalt(salt)
        .build()
    val generator = Argon2BytesGenerator().apply { init(parameters) }

    return ByteArray(outputSize).also { generator.generateBytes(phrase, it) }
}
