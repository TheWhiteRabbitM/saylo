package io.paritytech.polkadotapp.tools_authentication_impl.data.methods

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import dagger.hilt.android.qualifiers.ApplicationContext
import io.paritytech.polkadotapp.tools_authentication_api.domain.BiometricEnrollmentChangedException
import java.security.KeyStore
import java.security.UnrecoverableKeyException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.inject.Inject

private const val KEYSTORE = "AndroidKeyStore"
private const val ALIAS = "saylo_biometric_unlock"
private const val TRANSFORMATION = "AES/GCM/NoPadding"
private const val KEY_SIZE_BITS = 256
private const val KEY_CREATED = "created"

/** A key that Android destroys as soon as somebody adds a fingerprint or a face, or removes the lock of the phone. */
class BiometricEnrollmentKey @Inject constructor(@ApplicationContext context: Context) {
    private val prefs = context.getSharedPreferences("saylo_biometric_key", Context.MODE_PRIVATE)
    private val keyStore by lazy { KeyStore.getInstance(KEYSTORE).apply { load(null) } }

    /** Works only after a biometric prompt. The first use creates the key. */
    fun cipher(): Result<Cipher> = runCatching {
        val key = savedKey() ?: if (prefs.getBoolean(KEY_CREATED, false)) throw BiometricEnrollmentChangedException() else create()

        Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key) }
    }.recoverCatching { error ->
        throw if (error is KeyPermanentlyInvalidatedException || error is UnrecoverableKeyException) BiometricEnrollmentChangedException() else error
    }

    fun forget() {
        runCatching { keyStore.deleteEntry(ALIAS) }
        prefs.edit().clear().apply()
    }

    private fun savedKey(): SecretKey? = keyStore.getKey(ALIAS, null) as? SecretKey

    private fun create(): SecretKey {
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT)
            .setKeySize(KEY_SIZE_BITS)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)
            .build()
        val key = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).apply { init(spec) }.generateKey()
        prefs.edit().putBoolean(KEY_CREATED, true).apply()

        return key
    }
}
