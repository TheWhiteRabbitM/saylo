package io.paritytech.polkadotapp.feature_chats_impl.domain.groups

import io.novasama.substrate_sdk_android.encrypt.SignatureVerifier
import io.novasama.substrate_sdk_android.encrypt.SignatureWrapper
import io.novasama.substrate_sdk_android.encrypt.Signer
import io.paritytech.polkadotapp.chains.util.signing.MessageSigningContext
import io.paritytech.polkadotapp.common.domain.model.hexToDataByteArray
import io.paritytech.polkadotapp.common.domain.model.toDataByteArray
import io.paritytech.polkadotapp.feature_account_api.data.repository.AccountRepository
import io.paritytech.polkadotapp.feature_account_api.data.sign.AccountBytesSigner
import timber.log.Timber
import javax.inject.Inject

/** Proves who wrote a group message that arrives through another member, who could otherwise change it. */
class SayLoGroupSigner @Inject constructor(
    private val accountBytesSigner: AccountBytesSigner,
    private val accountRepository: AccountRepository,
) {
    suspend fun sign(payload: String): String {
        val signature = accountBytesSigner.signRawBytes(
            message = payload.toSignedBytes(),
            context = MessageSigningContext.trustedContent(),
            account = accountRepository.getWalletAccount(),
        )
        return signature.value.toDataByteArray().toString()
    }

    fun isSignedBy(author: String, payload: String, signature: String): Boolean = runCatching {
        SignatureVerifier.verify(
            signatureWrapper = SignatureWrapper.Sr25519(signature.hexToDataByteArray().value),
            messageHashing = Signer.MessageHashing.SUBSTRATE,
            data = payload.toSignedBytes(),
            publicKey = author.toAccountId().value,
        )
    }
        .onFailure { Timber.w(it, "Group signature could not be checked") }
        .getOrDefault(false)

    private fun String.toSignedBytes(): ByteArray = (SIGNED_PREFIX + this).encodeToByteArray()

    private companion object {
        const val SIGNED_PREFIX = "saylo-group-message:"
    }
}
