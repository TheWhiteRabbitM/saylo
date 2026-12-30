package io.paritytech.polkadotapp.feature_chats_impl.data.connection

import io.paritytech.polkadotapp.feature_chats_api.domain.chatRequest.ChatRequestServiceCoordinator
import io.paritytech.polkadotapp.chains.multiNetwork.ChainRegistry
import io.paritytech.polkadotapp.chains.multiNetwork.KnownChains
import io.paritytech.polkadotapp.chains.multiNetwork.connection.ChainConnection
import io.paritytech.polkadotapp.chains.multiNetwork.connection.ChainConnectionRefCounter
import io.paritytech.polkadotapp.chains.multiNetwork.connection.withConnectionEnabled
import io.paritytech.polkadotapp.feature_chats_api.domain.sessions.ContactChatSessionRefCounter
import io.paritytech.polkadotapp.feature_chats_api.domain.sessions.withSessionsEnabled
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ContactsRepository
import io.paritytech.polkadotapp.feature_chats_impl.domain.sessions.shouldStartPolling
import io.paritytech.polkadotapp.feature_device_sync_api.domain.activeInstallation.ActiveInstallationState
import io.paritytech.polkadotapp.feature_device_sync_api.domain.activeInstallation.ActiveInstallationStateProvider
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

private const val LABEL = "SayLoLiveConnection"

/** Keeps every active chat subscribed for as long as [hold] runs. */
class SayLoLiveConnection @Inject constructor(
    private val contactsRepository: ContactsRepository,
    private val sessionRefCounter: ContactChatSessionRefCounter,
    private val chainConnectionRefCounter: ChainConnectionRefCounter,
    private val chainRegistry: ChainRegistry,
    private val knownChains: KnownChains,
    private val activeInstallationStateProvider: ActiveInstallationStateProvider,
    private val chatRequestServices: ChatRequestServiceCoordinator,
) {
    suspend fun hold() {
        activeInstallationStateProvider.observeState()
            .map { it == ActiveInstallationState.THIS_INSTALLATION }
            .distinctUntilChanged()
            .collectLatest { isActive ->
                if (isActive) {
                    coroutineScope {
                        launch { holdChain() }
                        launch { holdSessions() }
                        launch { chatRequestServices.runChatRequestServices() }
                    }
                }
            }
    }

    /** Returns once the chats are really connected, not just apparently; see [ChainConnection.ensureAlive]. */
    suspend fun ensureAlive() = chainRegistry.getConnection(knownChains.people).ensureAlive()

    /** Connects every active chat, and looks for new chat requests, while [block] runs. */
    suspend fun <T> withChatsConnected(block: suspend () -> T): T {
        val contacts = contactsRepository.subscribeContactsWithChatRequests().first()
            .filter { it.shouldStartPolling() }
            .map { it.contact.accountId }
            .toSet()

        return chainConnectionRefCounter.withConnectionEnabled(knownChains.people, LABEL) {
            sessionRefCounter.withSessionsEnabled(contacts, LABEL) {
                coroutineScope {
                    val requests = launch { chatRequestServices.runChatRequestServices() }
                    try {
                        block()
                    } finally {
                        requests.cancel()
                    }
                }
            }
        }
    }

    private suspend fun holdChain() {
        chainConnectionRefCounter.withConnectionEnabled(knownChains.people, LABEL) { awaitCancellation() }
    }

    private suspend fun holdSessions() {
        contactsRepository.subscribeContactsWithChatRequests()
            .map { contacts -> contacts.filter { it.shouldStartPolling() }.map { it.contact.accountId }.toSet() }
            .distinctUntilChanged()
            .collectLatest { contacts ->
                Timber.i("sayloLiveConnection: holding ${contacts.size} chats")
                sessionRefCounter.withSessionsEnabled(contacts, LABEL) { awaitCancellation() }
            }
    }
}
