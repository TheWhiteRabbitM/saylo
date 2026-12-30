package io.paritytech.polkadotapp.feature_calls_impl.state

import io.paritytech.polkadotapp.feature_calls_api.domain.OfferId
import io.paritytech.polkadotapp.feature_calls_api.domain.models.ActiveCallState
import io.paritytech.polkadotapp.feature_calls_api.domain.models.CallDirection
import io.paritytech.polkadotapp.feature_calls_api.domain.models.CallStatus
import io.paritytech.polkadotapp.feature_calls_api.domain.models.isTerminal
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatId
import io.paritytech.polkadotapp.tools_media_connection_api.domain.models.MediaState
import io.paritytech.polkadotapp.tools_media_connection_api.domain.models.MediaTracks
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RealCallStateTracker @Inject constructor() : CallStateHolder {
    private val trackedCall = MutableStateFlow<TrackedCall?>(null)
    private val mediaTracks = MutableStateFlow(MediaTracks())
    private val mediaState = MutableStateFlow(MediaState())

    override fun observeTrackedCall(): Flow<TrackedCall?> = trackedCall.asStateFlow()
    override fun observeActiveCall(): Flow<ActiveCallState?> = trackedCall.map { it?.call }.distinctUntilChanged()
    override fun getActiveCall(): ActiveCallState? = trackedCall.value?.call

    override fun initCall(chatId: ChatId, offerId: OfferId, direction: CallDirection, initiatedWithVideo: Boolean) {
        val initialStatus = when (direction) {
            CallDirection.Outgoing -> CallStatus.Requesting
            CallDirection.Incoming -> CallStatus.Ringing
        }
        val call = ActiveCallState(chatId, offerId, direction, initialStatus, initiatedWithVideo)
        trackedCall.value = TrackedCall(call, detail = null)
    }

    override fun updateStatus(status: CallStatus, detail: CallDetail?) {
        // The session keeps reporting until the service stops, which must not bring an ended call back.
        trackedCall.update { if (it == null || it.call.status.isTerminal()) it else it.with(status, detail) }
    }

    override fun answerIfRinging(offerId: OfferId): Boolean = leaveRinging(offerId, CallStatus.Connecting, detail = null)

    override fun endIfRinging(offerId: OfferId): Boolean = leaveRinging(offerId, CallStatus.Ended, CallDetail.NoAnswer)

    override fun updateMediaTracks(tracks: MediaTracks) { mediaTracks.value = tracks }
    override fun observeMediaTracks(): StateFlow<MediaTracks> = mediaTracks.asStateFlow()

    override fun updateMediaState(state: MediaState) { mediaState.value = state }
    override fun observeMediaState(): StateFlow<MediaState> = mediaState.asStateFlow()

    override fun clear() {
        trackedCall.value = null
        mediaTracks.value = MediaTracks()
        mediaState.value = MediaState()
    }

    private fun leaveRinging(offerId: OfferId, status: CallStatus, detail: CallDetail?): Boolean {
        while (true) {
            val current = trackedCall.value
            if (current == null || current.call.offerId != offerId || !current.call.status.isRinging()) return false
            if (trackedCall.compareAndSet(current, current.with(status, detail))) return true
        }
    }

    private fun TrackedCall.with(status: CallStatus, detail: CallDetail?) = TrackedCall(call.copy(status = status), detail)
}
