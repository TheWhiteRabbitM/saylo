package io.paritytech.polkadotapp.feature_chats_impl.domain.security

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import io.paritytech.polkadotapp.common.domain.model.AccountId
import io.paritytech.polkadotapp.feature_account_api.domain.usecase.SharedSecretDerivationUseCase
import io.paritytech.polkadotapp.feature_chats_api.domain.model.Contact
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/**
 * A 60-digit code both people compute on their own phones from the two accounts and chat keys.
 * Matching codes mean nobody sits between them. "Verified" is remembered for the peer key it was
 * checked against, so it drops when the contact's chat key changes.
 */
@Singleton
class SayLoSecurityCheck @Inject constructor(
    @ApplicationContext context: Context,
    private val sharedSecretDerivation: SharedSecretDerivationUseCase,
) {
    private val prefs = context.getSharedPreferences("saylo_verified", Context.MODE_PRIVATE)
    private val verifiedKeys = MutableStateFlow(prefs.all.mapValues { it.value.toString() })

    fun observeVerified(): StateFlow<Map<String, String>> = verifiedKeys.asStateFlow()

    suspend fun code(contact: Contact, ourAccountId: AccountId): String {
        val ourKey = sharedSecretDerivation.deriveForDomain(contact.sharedSecretDerivationDomain).publicKey.bytes.value
        val theirKey = contact.chatKey.bytes.value

        val ours = ourAccountId.value + ourKey
        val theirs = contact.accountId.value + theirKey
        val (first, second) = if (compare(ours, theirs) <= 0) ours to theirs else theirs to ours

        val digest = MessageDigest.getInstance("SHA-512").digest(VERSION + first + second)
        val number = StringBuilder()
        var index = 0
        while (number.length < CODE_DIGITS) {
            val chunk = ((digest[index % digest.size].toInt() and 0xFF) shl 8) or (digest[(index + 1) % digest.size].toInt() and 0xFF)
            number.append((chunk % 100).toString().padStart(2, '0'))
            index += 2
        }
        return number.toString().take(CODE_DIGITS).chunked(5).joinToString(" ")
    }

    fun isVerified(contact: Contact): Boolean = verifiedKeys.value[contact.accountId.key()] == contact.chatKey.bytes.value.hex()

    fun setVerified(contact: Contact, verified: Boolean) {
        val key = contact.accountId.key()
        val editor = prefs.edit()
        if (verified) editor.putString(key, contact.chatKey.bytes.value.hex()) else editor.remove(key)
        editor.apply()
        verifiedKeys.value = prefs.all.mapValues { it.value.toString() }
    }

    private fun compare(a: ByteArray, b: ByteArray): Int {
        for (i in 0 until minOf(a.size, b.size)) {
            val diff = (a[i].toInt() and 0xFF) - (b[i].toInt() and 0xFF)
            if (diff != 0) return diff
        }
        return a.size - b.size
    }

    private fun AccountId.key(): String = toString().lowercase()

    private fun ByteArray.hex(): String = joinToString("") { "%02x".format(it) }

    private companion object {
        const val CODE_DIGITS = 60
        val VERSION = "SayLo-safety-v1".encodeToByteArray()
    }
}
