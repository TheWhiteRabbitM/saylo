package io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.voice

import android.content.Context
import android.net.Uri
import android.util.LruCache
import androidx.compose.runtime.Immutable
import io.paritytech.polkadotapp.common.utils.logFailure
import io.paritytech.polkadotapp.common.utils.runCancellableCatching
import io.paritytech.polkadotapp.feature_chats_impl.data.voice.AudioDecoder
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ShortBuffer
import kotlin.math.abs
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

internal const val WAVEFORM_BARS = 32

@Immutable
internal data class VoiceWaveform(val duration: Duration, val bars: ImmutableList<Float>)

/** The protocol has no room for a waveform, so each phone draws it from the sound itself. */
internal object VoiceWaveformReader {
    private val LONGEST_DRAWN = 15.minutes
    private val cache = LruCache<Uri, VoiceWaveform>(100)

    fun cached(uri: Uri): VoiceWaveform? = cache.get(uri)

    suspend fun read(context: Context, uri: Uri): VoiceWaveform? = cached(uri) ?: withContext(Dispatchers.IO) {
        runCancellableCatching { decode(context, uri) }
            .onSuccess { cache.put(uri, it) }
            .logFailure("VoiceWaveformReader.read")
            .getOrNull()
    }

    private suspend fun decode(context: Context, uri: Uri): VoiceWaveform {
        val peaks = mutableListOf<Float>()
        val duration = AudioDecoder.decode(context, uri, LONGEST_DRAWN) { samples, _, _ -> peaks += samples.peak() }
        return VoiceWaveform(duration, waveformBars(peaks, WAVEFORM_BARS).toImmutableList())
    }

    private fun ShortBuffer.peak(): Float {
        var peak = 0
        while (hasRemaining()) peak = maxOf(peak, abs(get().toInt()))
        return peak / Short.MAX_VALUE.toFloat()
    }
}

/** Squeezes [peaks] into [count] bars from 0 to 1, where the loudest one always reaches 1. */
internal fun waveformBars(peaks: List<Float>, count: Int): List<Float> {
    val loudest = peaks.maxOrNull() ?: 0f
    if (loudest <= 0f) return List(count) { 0f }

    return List(count) { bar ->
        val from = bar * peaks.size / count
        val to = maxOf(from + 1, (bar + 1) * peaks.size / count)
        peaks.subList(from, to).max() / loudest
    }
}
