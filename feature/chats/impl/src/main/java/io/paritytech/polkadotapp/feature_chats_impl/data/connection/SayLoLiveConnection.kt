package io.paritytech.polkadotapp.feature_chats_impl.data.connection

import io.paritytech.polkadotapp.chains.multiNetwork.KnownChains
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

private const val LABEL = "SayLoLiveConnection"

// Long enough for the connection to notice the release: a shorter gap is conflated away and nothing reconnects.
private val RECONNECT_GAP = 2.seconds

/** Keeps every active chat subscribed for as long as [hold] runs. */
class SayLoLiveConnection @Inject constructor(
    private val contactsRepository: ContactsRepository,
    private val sessionRefCounter: ContactChatSessionRefCounter,
    private val chainConnectionRefCounter: ChainConnectionRefCounter,
    private val knownChains: KnownChains,
    private val activeInstallationStateProvider: ActiveInstallationStateProvider,
) {
    /** Every new value of [refreshes] replaces the socket, which may have died silently while the phone slept. */
    suspend fun hold(refreshes: Flow<Int>) {
        activeInstallationStateProvider.observeState()
            .map { it == ActiveInstallationState.THIS_INSTALLATION }
            .distinctUntilChanged()
            .collectLatest { isActive ->
                if (isActive) {
                    coroutineScope {
                        launch { holdChain(refreshes) }
                        launch { holdSessions() }
                    }
                }
            }
    }

    private suspend fun holdChain(refreshes: Flow<Int>) {
        var isFirst = true
        refreshes.collectLatest {
            if (!isFirst) delay(RECONNECT_GAP)
            isFirst = false
            chainConnectionRefCounter.withConnectionEnabled(knownChains.people, LABEL) { awaitCancellation() }
        }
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
