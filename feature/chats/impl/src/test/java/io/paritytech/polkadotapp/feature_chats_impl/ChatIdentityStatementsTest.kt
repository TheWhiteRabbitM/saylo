package io.paritytech.polkadotapp.feature_chats_impl

import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.paritytech.polkadotapp.common.domain.model.intoAccountId
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatId
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatRequest
import io.paritytech.polkadotapp.feature_chats_api.domain.model.Contact
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ChatAcceptanceRepository
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ChatMessageRepository
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ChatRequestRepository
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ContactsRepository
import io.paritytech.polkadotapp.feature_chats_impl.domain.chatRequest.acceptance.ChatAcceptance
import io.paritytech.polkadotapp.feature_chats_impl.domain.identitySigning.ChatIdentityStatements
import io.paritytech.polkadotapp.feature_chats_impl.domain.identitySigning.IdentitySigningGate
import io.paritytech.polkadotapp.feature_statement_store_api.domain.models.StatementExpiry
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.time.Instant

class ChatIdentityStatementsTest {
    private val peer = ByteArray(32) { 3 }.intoAccountId()
    private val contact = mockk<Contact> {
        every { accountId } returns peer
        every { pendingChatRequestId } returns REQUEST_ID
    }
    private val contacts = mockk<ContactsRepository> { coEvery { getContacts() } returns listOf(contact) }
    private val requests = mockk<ChatRequestRepository> { coEvery { getById(REQUEST_ID) } returns null }
    private val acceptances = mockk<ChatAcceptanceRepository> { coEvery { getDelivered() } returns emptyList() }
    private val messages = mockk<ChatMessageRepository> {
        coEvery { getOldestUndeliveredTimestamp(ChatId.fromContact(peer)) } returns MESSAGE_AT
    }
    private val gate = mockk<IdentitySigningGate> { coEvery { hasConsent(peer) } returns false }
    private val statements = ChatIdentityStatements(contacts, requests, acceptances, messages, gate)

    @Test
    fun `an unanswered request signed by the identity is needed`() = runTest {
        givenRequest(ChatRequest.Status.PENDING, ChatRequest.Delivery.DeliveredByUsername(1u))

        assertNeededSince(REQUEST_AT)
    }

    @Test
    fun `an answered request is not`() = runTest {
        givenRequest(ChatRequest.Status.ACCEPTED, ChatRequest.Delivery.DeliveredByUsername(1u))

        assertNeededSince(null)
    }

    @Test
    fun `a request that another account has sent again is not`() = runTest {
        givenRequest(ChatRequest.Status.PENDING, ChatRequest.Delivery.DeliveredAnonymously(1u))

        assertNeededSince(null)
    }

    @Test
    fun `unconfirmed messages count only in chats signed by the identity`() = runTest {
        assertNeededSince(null)

        coEvery { gate.hasConsent(peer) } returns true
        assertNeededSince(MESSAGE_AT)
    }

    @Test
    fun `the oldest of all decides`() = runTest {
        givenRequest(ChatRequest.Status.PENDING, ChatRequest.Delivery.DeliveredUntracked)
        coEvery { gate.hasConsent(peer) } returns true
        coEvery { acceptances.getDelivered() } returns listOf(
            ChatAcceptance(peer, REQUEST_ID, "message", Instant.fromEpochMilliseconds(ACCEPTED_AT), ChatRequest.Delivery.DeliveredByUsername(1u))
        )

        assertNeededSince(ACCEPTED_AT)
    }

    private fun givenRequest(status: ChatRequest.Status, delivery: ChatRequest.Delivery) {
        coEvery { requests.getById(REQUEST_ID) } returns
            ChatRequest(REQUEST_ID, peer, REQUEST_AT, ChatRequest.Direction.OUTGOING, status, delivery, encodedContent = null)
    }

    private suspend fun assertNeededSince(timestamp: Long?) {
        val expected = timestamp?.let { StatementExpiry.createForTimestamp(Instant.fromEpochMilliseconds(it)) }
        assertEquals(expected, statements.lowestExpiry().getOrThrow())
    }

    private companion object {
        const val REQUEST_ID = "request"
        const val ACCEPTED_AT = 1_797_800_000_000L
        const val REQUEST_AT = 1_797_900_000_000L
        const val MESSAGE_AT = 1_798_000_000_000L
    }
}
