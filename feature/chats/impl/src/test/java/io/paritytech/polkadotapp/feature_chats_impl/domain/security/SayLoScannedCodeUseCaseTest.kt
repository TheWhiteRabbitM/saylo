package io.paritytech.polkadotapp.feature_chats_impl.domain.security

import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.verify
import io.paritytech.polkadotapp.feature_account_api.data.repository.AccountRepository
import io.paritytech.polkadotapp.feature_chats_api.domain.model.Contact
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ContactsRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SayLoScannedCodeUseCaseTest {
    private val alice: Contact = mockk(relaxed = true)
    private val bob: Contact = mockk(relaxed = true)
    private val contactsRepository: ContactsRepository = mockk()
    private val accountRepository: AccountRepository = mockk(relaxed = true)
    private val securityCheck: SayLoSecurityCheck = mockk(relaxed = true)
    private val scannedCode = SayLoScannedCodeUseCase(contactsRepository, accountRepository, securityCheck)

    init {
        coEvery { contactsRepository.getContacts() } returns listOf(alice, bob)
        coEvery { securityCheck.code(alice, any()) } returns "11111 22222"
        coEvery { securityCheck.code(bob, any()) } returns "33333 44444"
    }

    @Test
    fun `verifies only the contact the code belongs to`() = runBlocking<Unit> {
        assertEquals(Result.success(true), scannedCode.verify(securityCodeQrText("33333 44444")))

        verify(exactly = 1) { securityCheck.setVerified(bob, true) }
        verify(exactly = 0) { securityCheck.setVerified(alice, any()) }
    }

    @Test
    fun `verifies nobody when the code is different`() = runBlocking<Unit> {
        assertEquals(Result.success(false), scannedCode.verify(securityCodeQrText("33333 44445")))

        verify(exactly = 0) { securityCheck.setVerified(any(), any()) }
    }

    @Test
    fun `recognises only its own codes`() {
        assertTrue(scannedCode.isSecurityCode(securityCodeQrText("11111")))
        assertFalse(scannedCode.isSecurityCode("https://polkadot.app"))
    }
}
