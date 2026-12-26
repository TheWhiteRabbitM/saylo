package io.paritytech.polkadotapp.feature_chats_impl.data.worker

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import io.paritytech.polkadotapp.common.data.memory.ComputationalScope
import io.paritytech.polkadotapp.common.presentation.AppInitializer
import io.paritytech.polkadotapp.common.presentation.AppLifecycleObserver
import io.paritytech.polkadotapp.common.presentation.subscribeIsForeground
import io.paritytech.polkadotapp.common.utils.runCancellableCatching
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ChatMessageRepository
import io.paritytech.polkadotapp.feature_chats_impl.domain.scheduled.SayLoScheduledMessages
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import javax.inject.Inject

/** Closing the app right after writing must not leave the message behind until the next time it is opened. */
class SayLoDeliveryStarter @Inject constructor(
    @param:ApplicationContext private val appContext: Context,
    private val appLifecycleObserver: AppLifecycleObserver,
    private val chatMessageRepository: ChatMessageRepository,
    private val scheduledMessages: SayLoScheduledMessages,
) : AppInitializer {
    context(scope: ComputationalScope)
    override fun initialize(): Result<Unit> = runCancellableCatching {
        scheduledMessages.arm()
        if (scheduledMessages.due(System.currentTimeMillis()).isNotEmpty()) SayLoDeliveryWorker.enqueue(appContext)

        appLifecycleObserver.subscribeIsForeground()
            .flatMapLatest { isForeground ->
                if (isForeground) emptyFlow() else chatMessageRepository.subscribeHasUnsentMessages(SayLoDeliveryWorker.unsentSince())
            }
            .distinctUntilChanged()
            .filter { hasUnsent -> hasUnsent }
            .onEach { SayLoDeliveryWorker.enqueue(appContext) }
            .launchIn(scope)
    }
}
