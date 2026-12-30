@file:OptIn(ExperimentalCoroutinesApi::class)

package io.paritytech.polkadotapp.feature_calls_impl.service

import io.paritytech.polkadotapp.common.utils.currentTimestampFlow
import io.paritytech.polkadotapp.feature_calls_api.domain.models.CallStatus
import io.paritytech.polkadotapp.feature_calls_impl.state.CallDetail
import io.paritytech.polkadotapp.tools_media_connection_api.domain.models.PeerChannelConnectionState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.flow.transformLatest
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

internal val RECONNECT_GRACE_PERIOD = 20.seconds

internal data class CallProgress(
    val status: CallStatus,
    val detail: CallDetail?,
)

private enum class CallLink { Establishing, Established, Interrupted, Lost }

internal fun callProgress(
    connectionState: Flow<PeerChannelConnectionState>,
    statusBeforeConnected: Flow<CallStatus>,
): Flow<CallProgress> = flow {
    var connectedTimestamp: Long? = null

    val progress = connectionState.toCallLink().flatMapLatest { link ->
        if (link == CallLink.Established && connectedTimestamp == null) connectedTimestamp = System.currentTimeMillis()
        val start = connectedTimestamp

        when {
            link == CallLink.Lost -> flowOf(CallProgress(CallStatus.Failed, detail = null))

            start != null -> {
                val detail = CallDetail.Reconnecting.takeIf { link == CallLink.Interrupted }
                currentTimestampFlow(1.seconds).map { CallProgress(CallStatus.Connected((it - start).milliseconds), detail) }
            }

            else -> statusBeforeConnected.map { CallProgress(it, detail = null) }
        }
    }

    emitAll(progress)
}

internal fun outgoingStatusBeforeConnected(
    isAnswered: Flow<Boolean>,
    isDelivered: Flow<Boolean>,
): Flow<CallStatus> = combine(isAnswered, isDelivered) { answered, delivered ->
    when {
        answered -> CallStatus.Connecting
        delivered -> CallStatus.Ringing
        else -> CallStatus.Requesting
    }
}

// WebRTC also reports Connecting while it renegotiates media or recovers, so only Connected ends an interruption
// and Connecting alone never starts one.
private fun Flow<PeerChannelConnectionState>.toCallLink(): Flow<CallLink> =
    runningFold(CallLink.Establishing) { link, state ->
        when (state) {
            PeerChannelConnectionState.New,
            PeerChannelConnectionState.Connecting -> link

            PeerChannelConnectionState.Connected -> CallLink.Established
            PeerChannelConnectionState.Disconnected -> CallLink.Interrupted

            PeerChannelConnectionState.Failed,
            PeerChannelConnectionState.Closed -> CallLink.Lost
        }
    }
        .distinctUntilChanged()
        .transformLatest { link ->
            emit(link)
            if (link == CallLink.Interrupted) {
                delay(RECONNECT_GRACE_PERIOD)
                emit(CallLink.Lost)
            }
        }
