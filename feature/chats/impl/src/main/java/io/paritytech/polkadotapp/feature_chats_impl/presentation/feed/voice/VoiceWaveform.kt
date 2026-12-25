package io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.voice

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.util.LruCache
import androidx.compose.runtime.Immutable
import io.paritytech.polkadotapp.common.utils.logFailure
import io.paritytech.polkadotapp.common.utils.runCancellableCatching
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.time.Duration
import kotlin.time.Duration.Companion.microseconds
import kotlin.time.Duration.Companion.minutes

internal const val WAVEFORM_BARS = 32

@Immutable
internal data class VoiceWaveform(val duration: Duration, val bars: ImmutableList<Float>)

/** The protocol has no room for a waveform, so each phone draws it from the sound itself. */
internal object VoiceWaveformReader {
    private const val CODEC_WAIT_US = 10_000L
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
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, uri, null)
            val track = (0 until extractor.trackCount).first { extractor.getTrackFormat(it).mimeType().startsWith("audio/") }
            val format = extractor.getTrackFormat(track)
            val duration = format.getLong(MediaFormat.KEY_DURATION).microseconds
            extractor.selectTrack(track)

            val peaks = if (duration <= LONGEST_DRAWN) readPeaks(extractor, format) else emptyList()
            return VoiceWaveform(duration, waveformBars(peaks, WAVEFORM_BARS).toImmutableList())
        } finally {
            extractor.release()
        }
    }

    private suspend fun readPeaks(extractor: MediaExtractor, format: MediaFormat): List<Float> {
        val codec = MediaCodec.createDecoderByType(format.mimeType())
        try {
            codec.configure(format, null, null, 0)
            codec.start()

            val peaks = mutableListOf<Float>()
            val info = MediaCodec.BufferInfo()
            var isInputOver = false

            while (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM == 0) {
                currentCoroutineContext().ensureActive()

                if (!isInputOver) isInputOver = codec.feedFrom(extractor)

                val output = codec.dequeueOutputBuffer(info, CODEC_WAIT_US)
                if (output >= 0) {
                    codec.getOutputBuffer(output)?.let { if (info.size > 0) peaks += it.peak(info) }
                    codec.releaseOutputBuffer(output, false)
                }
            }
            return peaks
        } finally {
            codec.release()
        }
    }

    private fun MediaCodec.feedFrom(extractor: MediaExtractor): Boolean {
        val input = dequeueInputBuffer(CODEC_WAIT_US)
        if (input < 0) return false

        val size = getInputBuffer(input)?.let { extractor.readSampleData(it, 0) } ?: -1
        if (size < 0) {
            queueInputBuffer(input, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            return true
        }

        queueInputBuffer(input, 0, size, extractor.sampleTime, 0)
        extractor.advance()
        return false
    }

    private fun ByteBuffer.peak(info: MediaCodec.BufferInfo): Float {
        position(info.offset)
        limit(info.offset + info.size)
        val samples = slice().order(ByteOrder.nativeOrder()).asShortBuffer()
        var peak = 0
        while (samples.hasRemaining()) peak = maxOf(peak, abs(samples.get().toInt()))
        return peak / Short.MAX_VALUE.toFloat()
    }

    private fun MediaFormat.mimeType(): String = getString(MediaFormat.KEY_MIME).orEmpty()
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
