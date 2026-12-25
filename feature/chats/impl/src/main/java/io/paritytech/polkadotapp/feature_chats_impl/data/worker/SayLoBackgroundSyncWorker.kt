package io.paritytech.polkadotapp.feature_chats_impl.data.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import io.paritytech.polkadotapp.chains.multiNetwork.KnownChains
import io.paritytech.polkadotapp.chains.multiNetwork.connection.ChainConnectionRefCounter
import io.paritytech.polkadotapp.chains.multiNetwork.connection.withConnectionEnabled
import io.paritytech.polkadotapp.common.data.app.AppLifecycleState
import io.paritytech.polkadotapp.common.presentation.AppLifecycleObserver
import io.paritytech.polkadotapp.common.utils.runCancellableCatching
import io.paritytech.polkadotapp.common.utils.toWorkerResult
import io.paritytech.polkadotapp.feature_chats_api.domain.sessions.ContactChatSessionRefCounter
import io.paritytech.polkadotapp.feature_chats_api.domain.sessions.withSessionsEnabled
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ContactsRepository
import io.paritytech.polkadotapp.feature_chats_impl.domain.sessions.shouldStartPolling
import io.paritytech.polkadotapp.feature_device_sync_api.data.worker.runWorkOnThisInstallation
import io.paritytech.polkadotapp.feature_device_sync_api.domain.activeInstallation.ActiveInstallationStateProvider
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import timber.log.Timber
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

// SayLo: this build gets no push, so a periodic run opens the chat sessions for a while to pull new messages
// (which notify through IncomingChatMessageProcessor) and to flush queued outgoing ones.
@HiltWorker
class SayLoBackgroundSyncWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted parameters: WorkerParameters,
    private val contactsRepository: ContactsRepository,
    private val sessionRefCounter: ContactChatSessionRefCounter,
    private val chainConnectionRefCounter: ChainConnectionRefCounter,
    private val knownChains: KnownChains,
    private val appLifecycleObserver: AppLifecycleObserver,
    private val activeInstallationStateProvider: ActiveInstallationStateProvider,
) : CoroutineWorker(appContext, parameters) {
    override suspend fun doWork(): Result = activeInstallationStateProvider.runWorkOnThisInstallation {
        val outcome = runCancellableCatching {
            if (appLifecycleObserver.getCurrentState() == AppLifecycleState.FOREGROUND) {
                Timber.i("sayloBackgroundSync: app in foreground, sessions already running")
                return@runCancellableCatching
            }
            val contacts = contactsRepository.subscribeContactsWithChatRequests().first()
                .filter { it.shouldStartPolling() }
                .map { it.contact.accountId }
                .toSet()
            if (contacts.isEmpty()) return@runCancellableCatching

            chainConnectionRefCounter.withConnectionEnabled(knownChains.people, WORK_NAME) {
                sessionRefCounter.withSessionsEnabled(contacts, WORK_NAME) {
                    Timber.i("sayloBackgroundSync: polling ${contacts.size} chats")
                    delay(SYNC_WINDOW)
                }
            }
        }
        outcome.onFailure { Timber.e(it, "sayloBackgroundSync: run failed") }
        outcome.toWorkerResult(retryOnFailure = false)
    }

    companion object {
        const val WORK_NAME = "SayLoBackgroundSync"

        private val SYNC_INTERVAL = 15.minutes
        private val SYNC_WINDOW = 60.seconds

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<SayLoBackgroundSyncWorker>(
                repeatInterval = SYNC_INTERVAL.inWholeSeconds,
                repeatIntervalTimeUnit = TimeUnit.SECONDS,
            )
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()

            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
