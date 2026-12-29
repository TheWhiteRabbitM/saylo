package io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageId
import kotlinx.coroutines.delay
import timber.log.Timber
import kotlin.time.Duration.Companion.milliseconds

private val PROGRESS_STEP = 50.milliseconds

internal val LocalVoicePlayer = staticCompositionLocalOf<VoicePlayer?> { null }

/** Plays one voice message at a time and keeps playing while its bubble is scrolled away. */
@Stable
internal class VoicePlayer(private val context: Context) {
    var currentId by mutableStateOf<ChatMessageId?>(null)
        private set
    var isPlaying by mutableStateOf(false)
        private set
    var progress by mutableFloatStateOf(0f)
        private set

    /** Given the voice that just finished, the next one to play on its own, or null to stop. */
    var nextAfter: ((ChatMessageId) -> Pair<ChatMessageId, Uri>?)? = null

    private var player: MediaPlayer? = null
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val speech = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(speech)
        .setOnAudioFocusChangeListener { change -> if (change < 0) pause() }
        .build()

    fun toggle(id: ChatMessageId, uri: Uri) {
        when {
            id != currentId -> open(id, uri)
            isPlaying -> pause()
            else -> resume()
        }
    }

    fun seekTo(fraction: Float) {
        val active = player ?: return
        active.seekTo((active.duration * fraction).toInt())
        progress = fraction
    }

    fun updateProgress() {
        val active = player ?: return
        progress = active.currentPosition / active.duration.coerceAtLeast(1).toFloat()
    }

    fun pause() {
        if (isPlaying) player?.pause()
        isPlaying = false
        audioManager.abandonAudioFocusRequest(focusRequest)
    }

    fun close() {
        pause()
        player?.release()
        player = null
        currentId = null
        progress = 0f
    }

    private fun open(id: ChatMessageId, uri: Uri) {
        close()
        val newPlayer = MediaPlayer()

        runCatching {
            newPlayer.setAudioAttributes(speech)
            newPlayer.setDataSource(context, uri)
            newPlayer.setOnCompletionListener {
                val next = currentId?.let { finished -> nextAfter?.invoke(finished) }
                if (next != null) open(next.first, next.second) else close()
            }
            newPlayer.setOnErrorListener { _, _, _ ->
                close()
                true
            }
            newPlayer.prepare()
        }.onSuccess {
            player = newPlayer
            currentId = id
            resume()
        }.onFailure {
            Timber.w(it, "Voice message cannot be played")
            newPlayer.release()
        }
    }

    private fun resume() {
        if (audioManager.requestAudioFocus(focusRequest) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return
        player?.start()
        isPlaying = player != null
    }
}

@Composable
internal fun rememberVoicePlayer(): VoicePlayer {
    val context = LocalContext.current
    val player = remember { VoicePlayer(context.applicationContext) }

    LaunchedEffect(player.isPlaying) {
        while (player.isPlaying) {
            player.updateProgress()
            delay(PROGRESS_STEP)
        }
    }
    DisposableEffect(player) {
        onDispose { player.close() }
    }

    return player
}
