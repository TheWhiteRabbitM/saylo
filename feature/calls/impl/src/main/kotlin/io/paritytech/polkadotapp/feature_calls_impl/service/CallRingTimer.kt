@file:OptIn(ExperimentalCoroutinesApi::class)

package io.paritytech.polkadotapp.feature_calls_impl.service

import io.paritytech.polkadotapp.common.utils.runCancellableCatching
import io.paritytech.polkadotapp.feature_calls_api.domain.ExternalCallSignaling
import io.paritytech.polkadotapp.feature_calls_api.domain.OfferId
import io.paritytech.polkadotapp.feature_calls_api.domain.models.ActiveCallState
import io.paritytech.polkadotapp.feature_calls_api.domain.models.CallDirection
import io.paritytech.polkadotapp.feature_calls_impl.state.CallStateHolder
import io.paritytech.polkadotapp.feature_calls_impl.state.isRinging
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.flow.transformLatest
import timber.log.Timber
import javax.inject.Inject
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

internal val INCOMING_RING_TIMEOUT = 60.seconds
internal val OUTGOING_RING_TIMEOUT = 75.seconds

class CallRingTimer @Inject constructor(
    private val callStateHolder: CallStateHolder,
    private val externalCallSignaling: ExternalCallSignaling,
) {
    suspend fun endIfUnanswered(offerId: OfferId): Boolean {
        // An outgoing call waits again from the moment it reaches the other phone, so that phone always stops first.
        val unanswered = callStateHolder.observeActiveCall()
            .takeWhile { it != null && it.offerId == offerId && it.status.isRinging() }
            .transformLatest<ActiveCallState?, ActiveCallState> { call ->
                if (call != null) {
                    delay(call.direction.ringTimeout())
                    emit(call)
                }
            }
            .firstOrNull()

        if (unanswered == null || !callStateHolder.endIfRinging(offerId)) return false
        Timber.i("endIfUnanswered: nobody answered, direction=${unanswered.direction}, offerId=$offerId")

        // The caller closes the call. A close from the called phone would be recorded as a declined call.
        if (unanswered.direction == CallDirection.Outgoing) {
            runCancellableCatching { externalCallSignaling.sendCloseSignal(offerId, unanswered.chatId) }
                .onFailure { Timber.w(it, "endIfUnanswered: failed to send close signal, offerId=$offerId") }
        }
        return true
    }

    private fun CallDirection.ringTimeout(): Duration = when (this) {
        CallDirection.Incoming -> INCOMING_RING_TIMEOUT
        CallDirection.Outgoing -> OUTGOING_RING_TIMEOUT
    }
}
