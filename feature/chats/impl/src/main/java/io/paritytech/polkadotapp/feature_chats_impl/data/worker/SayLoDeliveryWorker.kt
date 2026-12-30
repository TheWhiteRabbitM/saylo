package io.paritytech.polkadotapp.feature_chats_impl.data.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import io.paritytech.polkadotapp.common.utils.runCancellableCatching
import io.paritytech.polkadotapp.feature_chats_impl.data.connection.SayLoLiveConnection
import io.paritytech.polkadotapp.feature_chats_impl.data.hop.transfer.hopTransferForegroundInfo
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ChatMessageRepository
import io.paritytech.polkadotapp.feature_chats_impl.domain.interactors.ChatFeedInteractor
import io.paritytech.polkadotapp.feature_chats_impl.domain.scheduled.SayLoScheduledMessages
import io.paritytech.polkadotapp.feature_device_sync_api.data.worker.runWorkOnThisInstallation
import io.paritytech.polkadotapp.feature_device_sync_api.domain.activeInstallation.ActiveInstallationStateProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import java.util.concurrent.TimeUnit
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import io.paritytech.polkadotapp.common.R as RCommon

/** Writes the scheduled messages whose time has come, then stays connected until everything has left this phone. */
@HiltWorker
class SayLoDeliveryWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted parameters: WorkerParameters,
    private val scheduledMessages: SayLoScheduledMessages,
    private val chatFeedInteractor: ChatFeedInteractor,
    private val chatMessageRepository: ChatMessageRepository,
    private val liveConnection: SayLoLiveConnection,
    private val activeInstallationStateProvider: ActiveInstallationStateProvider,
) : CoroutineWorker(appContext, parameters) {
    override suspend fun doWork(): Result = activeInstallationStateProvider.runWorkOnThisInstallation {
        val written = writeDueMessages()
        scheduledMessages.arm()

        val delivered = runCancellableCatching { liveConnection.withChatsConnected { awaitDelivery() } }
            .onFailure { Timber.w(it, "sayloDelivery: could not connect") }
            .getOrDefault(false)

        if ((written && delivered) || runAttemptCount >= MAX_RETRIES) Result.success() else Result.retry()
    }

    override suspend fun getForegroundInfo(): ForegroundInfo = hopTransferForegroundInfo(
        context = applicationContext,
        notificationId = NOTIFICATION_ID,
        titleRes = RCommon.string.instant_notifications_active_title,
        messageRes = RCommon.string.message_delivery_in_progress,
    )

    private suspend fun writeDueMessages(): Boolean = scheduledMessages.due(System.currentTimeMillis()).map { message ->
        runCancellableCatching {
            if (scheduledMessages.isPending(message)) {
                chatFeedInteractor.sendTextMessage(scheduledMessages.chatIdOf(message), message.text, message.replyTo).getOrThrow()
                scheduledMessages.remove(message)
            }
        }.onFailure { Timber.w(it, "sayloDelivery: scheduled message not written") }.isSuccess
    }.all { it }

    private suspend fun awaitDelivery(): Boolean = withTimeoutOrNull(DELIVERY_LIMIT) {
        chatMessageRepository.subscribeHasUnsentMessages(unsentSince()).first { hasUnsent -> !hasUnsent }
    } != null

    companion object {
        private const val WORK_NAME = "SayLoDelivery"
        private const val NOTIFICATION_ID = 7202
        private const val MAX_RETRIES = 4

        private val DELIVERY_LIMIT = 45.seconds
        private val RETRY_BACKOFF = 30.seconds

        // Older messages wait for something else, such as a chat request nobody has accepted yet.
        private val RECENT: Duration = 10.minutes

        fun unsentSince(): Long = System.currentTimeMillis() - RECENT.inWholeMilliseconds

        fun enqueue(context: Context) {
            val request = OneTimeWorkRequestBuilder<SayLoDeliveryWorker>()
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, RETRY_BACKOFF.inWholeSeconds, TimeUnit.SECONDS)
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        }
    }
}
