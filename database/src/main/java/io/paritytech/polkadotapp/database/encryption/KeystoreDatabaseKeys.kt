package io.paritytech.polkadotapp.database.encryption

import android.annotation.SuppressLint
import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Keeps the database key wrapped by a key that never leaves the phone's secure hardware. */
internal class KeystoreDatabaseKeys(context: Context) : DatabaseKeys {
    private val prefs = context.getSharedPreferences("saylo_database", Context.MODE_PRIVATE)

    override fun find(): ByteArray? {
        val wrapped = prefs.getString(WRAPPED_KEY, null)?.let { Base64.decode(it, Base64.NO_WRAP) } ?: return null
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, wrappingKey(), GCMParameterSpec(TAG_BITS, wrapped, 0, IV_BYTES))
        return cipher.doFinal(wrapped, IV_BYTES, wrapped.size - IV_BYTES).asRawKey()
    }

    // The database must not be encrypted before its key is safely on disk.
    @SuppressLint("UseKtx")
    override fun create(): ByteArray {
        val key = ByteArray(KEY_BYTES).also(SecureRandom()::nextBytes)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, wrappingKey())
        val wrapped = cipher.iv + cipher.doFinal(key)

        check(prefs.edit().putString(WRAPPED_KEY, Base64.encodeToString(wrapped, Base64.NO_WRAP)).commit()) {
            "The database key could not be saved"
        }
        return checkNotNull(find())
    }

    private fun wrappingKey(): SecretKey {
        val keyStore = KeyStore.getInstance(PROVIDER).apply { load(null) }
        return keyStore.getKey(ALIAS, null) as? SecretKey ?: generateWrappingKey()
    }

    private fun generateWrappingKey(): SecretKey {
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(KEY_BYTES * Byte.SIZE_BITS)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).run {
            init(spec)
            generateKey()
        }
    }

    // SQLCipher uses a key written this way as it is, instead of stretching it like a password.
    private fun ByteArray.asRawKey(): ByteArray = "x'${joinToString("") { "%02x".format(it) }}'".toByteArray()

    private companion object {
        const val PROVIDER = "AndroidKeyStore"
        const val ALIAS = "saylo_database"
        const val WRAPPED_KEY = "wrapped_key"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val TAG_BITS = 128
        const val IV_BYTES = 12
        const val KEY_BYTES = 32
    }
}
