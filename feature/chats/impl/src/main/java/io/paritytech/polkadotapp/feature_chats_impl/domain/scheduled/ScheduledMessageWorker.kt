package io.paritytech.polkadotapp.feature_chats_impl.domain.scheduled

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import io.paritytech.polkadotapp.feature_chats_impl.domain.interactors.ChatFeedInteractor
import timber.log.Timber

@HiltWorker
class ScheduledMessageWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted parameters: WorkerParameters,
    private val scheduledMessages: SayLoScheduledMessages,
    private val chatFeedInteractor: ChatFeedInteractor,
) : CoroutineWorker(appContext, parameters) {
    override suspend fun doWork(): Result {
        scheduledMessages.takeDue(System.currentTimeMillis()).forEach { message ->
            runCatching {
                chatFeedInteractor.sendTextMessage(scheduledMessages.chatIdOf(message), message.text, replyToMessageId = null)
            }.onFailure {
                Timber.w(it, "Scheduled message ${message.id} not sent, retrying later")
                scheduledMessages.schedule(scheduledMessages.chatIdOf(message), message.text, System.currentTimeMillis() + RETRY_DELAY_MS)
            }
        }
        return Result.success()
    }

    private companion object {
        const val RETRY_DELAY_MS = 15 * 60 * 1000L
    }
}
