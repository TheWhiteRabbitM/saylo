package io.paritytech.polkadotapp.feature_chats_impl.domain.security

import io.paritytech.polkadotapp.common.utils.runCancellableCatching
import io.paritytech.polkadotapp.feature_account_api.data.repository.AccountRepository
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ContactsRepository
import javax.inject.Inject

private const val QR_PREFIX = "saylo-check:"

fun securityCodeQrText(code: String): String = QR_PREFIX + code.filter(Char::isDigit)

/** Both phones compute the same code, so the one read from the other phone tells which contact it belongs to. */
class SayLoScannedCodeUseCase @Inject constructor(
    private val contactsRepository: ContactsRepository,
    private val accountRepository: AccountRepository,
    private val securityCheck: SayLoSecurityCheck,
) {
    fun isSecurityCode(qrText: String): Boolean = qrText.startsWith(QR_PREFIX)

    /** @return whether a contact had this very code and is now marked as verified. */
    suspend fun verify(qrText: String): Result<Boolean> = runCancellableCatching {
        val ourAccountId = accountRepository.getWalletAccount().defaultAccountId()
        val contact = contactsRepository.getContacts()
            .firstOrNull { securityCodeQrText(securityCheck.code(it, ourAccountId)) == qrText }

        contact?.let { securityCheck.setVerified(it, verified = true) }
        contact != null
    }
}
