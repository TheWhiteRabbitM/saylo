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
import io.paritytech.polkadotapp.common.utils.toWorkerResult
import io.paritytech.polkadotapp.feature_chats_impl.data.update.SayLoUpdateNotifier
import io.paritytech.polkadotapp.feature_chats_impl.data.update.SayLoUpdateRepository
import timber.log.Timber
import java.util.concurrent.TimeUnit

@HiltWorker
class SayLoUpdateWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted parameters: WorkerParameters,
    private val repository: SayLoUpdateRepository,
    private val notifier: SayLoUpdateNotifier,
) : CoroutineWorker(appContext, parameters) {
    override suspend fun doWork(): Result = repository.checkForUnnotified()
        .onSuccess { update -> if (update != null && notifier.notify(update)) repository.markNotified(update) }
        .onFailure { Timber.w(it, "Update check failed") }
        .toWorkerResult(retryOnFailure = false)

    companion object {
        private const val WORK_NAME = "SayLoUpdateCheck"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<SayLoUpdateWorker>(1, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
