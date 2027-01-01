package io.paritytech.polkadotapp.feature_chats_impl.domain.identitySigning

import io.paritytech.polkadotapp.common.utils.runCancellableCatching
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatId
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatRequest
import io.paritytech.polkadotapp.feature_chats_api.domain.model.Contact
import io.paritytech.polkadotapp.feature_chats_api.domain.model.isPendingOutgoing
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ChatAcceptanceRepository
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ChatMessageRepository
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ChatRequestRepository
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ContactsRepository
import io.paritytech.polkadotapp.feature_statement_store_api.domain.NeededIdentityStatements
import io.paritytech.polkadotapp.feature_statement_store_api.domain.models.StatementExpiry
import javax.inject.Inject
import kotlin.time.Instant

/** Requests, acceptances and messages that our identity account signed and the contact has not answered or confirmed. */
class ChatIdentityStatements @Inject constructor(
    private val contactsRepository: ContactsRepository,
    private val chatRequestRepository: ChatRequestRepository,
    private val chatAcceptanceRepository: ChatAcceptanceRepository,
    private val chatMessageRepository: ChatMessageRepository,
    private val identitySigningGate: IdentitySigningGate,
) : NeededIdentityStatements {
    override suspend fun lowestExpiry(): Result<ULong?> = runCancellableCatching {
        val contacts = contactsRepository.getContacts()
        val waitingSince = contacts.mapNotNull { unansweredRequest(it) } +
            contacts.mapNotNull { unconfirmedMessage(it) } +
            unconfirmedAcceptances()

        waitingSince.minOrNull()?.let(StatementExpiry::createForTimestamp)
    }

    private suspend fun unansweredRequest(contact: Contact): Instant? {
        val request = contact.pendingChatRequestId?.let { chatRequestRepository.getById(it) } ?: return null

        return Instant.fromEpochMilliseconds(request.timestamp)
            .takeIf { request.isPendingOutgoing() && request.delivery.mayBeSignedByIdentity() }
    }

    private suspend fun unconfirmedMessage(contact: Contact): Instant? {
        if (!identitySigningGate.hasConsent(contact.accountId)) return null

        return chatMessageRepository.getOldestUndeliveredTimestamp(ChatId.fromContact(contact.accountId))
            ?.let(Instant::fromEpochMilliseconds)
    }

    private suspend fun unconfirmedAcceptances(): List<Instant> {
        return chatAcceptanceRepository.getDelivered()
            .filter { it.delivery.mayBeSignedByIdentity() }
            .map { it.acceptedAt }
    }

    private fun ChatRequest.Delivery.mayBeSignedByIdentity(): Boolean = when (this) {
        is ChatRequest.Delivery.DeliveredByUsername, ChatRequest.Delivery.DeliveredUntracked -> true

        is ChatRequest.Delivery.DeliveredAnonymously, ChatRequest.Delivery.Undelivered, ChatRequest.Delivery.Failed -> false
    }
}
