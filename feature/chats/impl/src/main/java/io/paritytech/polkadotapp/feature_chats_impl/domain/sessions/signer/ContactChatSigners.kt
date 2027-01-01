package io.paritytech.polkadotapp.feature_chats_impl.domain.sessions.signer

import io.paritytech.polkadotapp.feature_chats_impl.domain.identitySigning.isAwaitingIdentitySigningConsent
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import io.novasama.substrate_sdk_android.encrypt.keypair.substrate.Sr25519Keypair
import io.paritytech.polkadotapp.common.domain.model.AccountId
import io.paritytech.polkadotapp.common.domain.model.toDataByteArray
import io.paritytech.polkadotapp.common.utils.CoroutineDispatchers
import io.paritytech.polkadotapp.common.utils.exponentialRetryDelay
import io.paritytech.polkadotapp.common.utils.flatMap
import io.paritytech.polkadotapp.common.utils.retryUntilSuccess
import io.paritytech.polkadotapp.feature_chats_api.domain.model.Contact
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ContactsRepository
import io.paritytech.polkadotapp.feature_chats_impl.domain.identitySigning.IdentitySigningGate
import io.paritytech.polkadotapp.feature_chats_impl.domain.identitySigning.awaitRetry
import io.paritytech.polkadotapp.feature_chats_impl.domain.sessions.isActiveChat
import io.paritytech.polkadotapp.feature_statement_store_api.domain.slotAllocator.StatementStoreSlotAllocator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import timber.log.Timber
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

interface ContactChatSigners {
    // Suspends while the chat is not active (pending, blocked or left), so only active chats ever claim a slot.
    suspend fun keypairFor(contact: Contact): Sr25519Keypair

    fun warmUp(contact: Contact)

    /** Forgets the chat's signer and drops its slot when this process resolved it; [InactiveChatSlotReleaser] drops the rest. */
    suspend fun release(contactAccountId: AccountId): Result<Unit>
}

@Singleton
class RealContactChatSigners @Inject constructor(
    private val resolver: ContactChatSignerResolver,
    private val slotAllocator: StatementStoreSlotAllocator,
    private val contactsRepository: ContactsRepository,
    private val identitySigningGate: IdentitySigningGate,
    dispatchers: CoroutineDispatchers,
) : ContactChatSigners, CoroutineScope {
    override val coroutineContext = dispatchers.io + SupervisorJob()

    private val retryDelay = exponentialRetryDelay(initialDelay = 2.seconds, maxDelay = 5.minutes)
    private val resolutions = ConcurrentHashMap<AccountId, Deferred<ContactChatSigner>>()
    private val stuck = MutableStateFlow<Set<AccountId>>(emptySet())
    private val neededNow = MutableStateFlow<Set<AccountId>>(emptySet())

    // SayLo: a signer that keeps failing for a reason other than the consent prompt otherwise leaves messages pending
    // without any sign in the chat.
    fun observeStuck(): StateFlow<Set<AccountId>> = stuck.asStateFlow()

    override suspend fun keypairFor(contact: Contact): Sr25519Keypair {
        awaitActiveChat(contact.accountId)

        neededNow.update { it + contact.accountId }
        return try {
            currentSigner(contact).keypair
        } finally {
            neededNow.update { it - contact.accountId }
        }
    }

    override fun warmUp(contact: Contact) {
        resolutionFor(contact)
    }

    override suspend fun release(contactAccountId: AccountId): Result<Unit> {
        val forgotten = forget(contactAccountId) ?: return Result.success(Unit)
        if (forgotten.kind != ChatSignerKind.PRIVATE) return Result.success(Unit)

        return slotAllocator.deallocateAllSlots(forgotten.keypair.publicKey.toDataByteArray())
    }

    private suspend fun awaitActiveChat(contactAccountId: AccountId) {
        contactsRepository.subscribeContact(contactAccountId).first { it?.isActiveChat() == true }
    }

    // Cancelled before deallocating so an in-flight allocation cannot re-insert a slot row after release.
    private suspend fun forget(contactAccountId: AccountId): ContactChatSigner? {
        val resolution = resolutions.remove(contactAccountId)
        val resolved = resolution?.takeIf { it.isCompleted }?.let { runCatching { it.await() }.getOrNull() }
        resolution?.cancelAndJoin()

        return resolved
    }

    // A signer covers only the period it was resolved in. The next period checks the chat's slot again, so a username
    // fallback gives way to the chat's own account (chat-spec RFC-0005 §4), and a slot that no row tracks does not
    // lapse: a chat blocked or left, then active again within one period, reuses its slot without a row to renew.
    private suspend fun currentSigner(contact: Contact): ContactChatSigner {
        val resolution = resolutionFor(contact)
        val signer = resolution.await()
        if (signer.period == slotAllocator.currentPeriod()) return signer

        resolutions.remove(contact.accountId, resolution)
        return resolutionFor(contact).await()
    }

    private fun resolutionFor(contact: Contact): Deferred<ContactChatSigner> {
        return resolutions.computeIfAbsent(contact.accountId) {
            async { resolveUntilSuccess(contact) }
        }
    }

    // A chat with something to send goes first. The others only warm up, and wait to be renewed apart from each other.
    private suspend fun awaitTurn(contact: Contact): Result<Unit> {
        if (contact.accountId in neededNow.value) return Result.success(Unit)

        val isNeeded = neededNow.filter { contact.accountId in it }.map { Result.success(Unit) }
        return merge(isNeeded, flow { emit(resolver.awaitRenewal(contact)) }).first()
    }

    private suspend fun resolveUntilSuccess(contact: Contact): ContactChatSigner {
        var failures = 0
        val signer = try {
            retryUntilSuccess(
            retryDelay = retryDelay,
            awaitRetry = { error, retryIn ->
                if (!error.isAwaitingIdentitySigningConsent()) {
                    failures++
                    if (failures >= STUCK_AFTER_FAILURES) stuck.update { it + contact.accountId }
                }
                identitySigningGate.awaitRetry(contact.accountId, error, retryIn)
            },
            ) { awaitTurn(contact).flatMap { resolver.resolve(contact) } }
        } finally {
            stuck.update { it - contact.accountId }
        }

        Timber.i("ContactChatSigners: chat with ${contact.username} resolved to ${signer.kind}")
        return signer
    }
}

private const val STUCK_AFTER_FAILURES = 4
