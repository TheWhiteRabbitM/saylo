package io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.voice

import androidx.compose.runtime.Immutable
import io.paritytech.polkadotapp.feature_chats_impl.data.voice.VoiceRecorder
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes

@Immutable
data class VoiceRecordingState(
    val elapsed: Duration,
    val levels: ImmutableList<Float>,
    val isCapturing: Boolean,
)

class VoiceRecordingController @Inject constructor(
    private val recorder: VoiceRecorder,
) {
    private val _state = MutableStateFlow<VoiceRecordingState?>(null)
    val state: StateFlow<VoiceRecordingState?> = _state.asStateFlow()

    private var capture: Job? = null
    private var recording: File? = null

    fun start(scope: CoroutineScope): Result<Unit> {
        if (_state.value != null) return Result.success(Unit)

        return recorder.start().onSuccess {
            _state.value = VoiceRecordingState(elapsed = Duration.ZERO, levels = persistentListOf(), isCapturing = true)
            capture = scope.launch { followCapture() }
        }
    }

    /** Stops listening but keeps what was recorded, so it can still be sent. */
    fun finish(): File? {
        if (_state.value?.isCapturing == true) {
            capture?.cancel()
            recording = recorder.stop()
            _state.update { it?.copy(isCapturing = false) }
        }
        return recording
    }

    fun discard() {
        capture?.cancel()
        recorder.discard()
        recording = null
        _state.value = null
    }

    private suspend fun followCapture() {
        while ((_state.value?.elapsed ?: MAX_DURATION) < MAX_DURATION) {
            delay(TICK)
            val level = recorder.level()
            _state.update { it?.copy(elapsed = it.elapsed + TICK, levels = (it.levels + level).takeLast(SHOWN_LEVELS).toImmutableList()) }
        }
        finish()
    }

    private companion object {
        val TICK = 100.milliseconds
        val MAX_DURATION = 10.minutes
        const val SHOWN_LEVELS = 60
    }
}
