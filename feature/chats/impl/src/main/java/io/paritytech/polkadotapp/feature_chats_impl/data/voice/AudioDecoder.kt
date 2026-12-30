package io.paritytech.polkadotapp.feature_chats_impl.data.voice

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.nio.ByteOrder
import java.nio.ShortBuffer
import kotlin.time.Duration
import kotlin.time.Duration.Companion.microseconds

/** Turns a recording into sound samples, with the phone's own decoders. */
internal object AudioDecoder {
    private const val CODEC_WAIT_US = 10_000L

    /** Hands the samples over block by block. Nothing is decoded when the recording lasts more than [longest]. */
    suspend fun decode(
        context: Context,
        uri: Uri,
        longest: Duration,
        onBlock: (samples: ShortBuffer, sampleRate: Int, channels: Int) -> Unit,
    ): Duration {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, uri, null)
            val track = (0 until extractor.trackCount).first { extractor.getTrackFormat(it).mimeType().startsWith("audio/") }
            val format = extractor.getTrackFormat(track)
            val duration = format.getLong(MediaFormat.KEY_DURATION).microseconds
            extractor.selectTrack(track)

            if (duration <= longest) decodeTrack(extractor, format, onBlock)
            return duration
        } finally {
            extractor.release()
        }
    }

    private suspend fun decodeTrack(extractor: MediaExtractor, format: MediaFormat, onBlock: (ShortBuffer, Int, Int) -> Unit) {
        val codec = MediaCodec.createDecoderByType(format.mimeType())
        try {
            codec.configure(format, null, null, 0)
            codec.start()

            val info = MediaCodec.BufferInfo()
            var isInputOver = false

            while (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM == 0) {
                currentCoroutineContext().ensureActive()

                if (!isInputOver) isInputOver = codec.feedFrom(extractor)

                val output = codec.dequeueOutputBuffer(info, CODEC_WAIT_US)
                if (output >= 0) {
                    if (info.size > 0) codec.readBlock(output, info, onBlock)
                    codec.releaseOutputBuffer(output, false)
                }
            }
        } finally {
            codec.release()
        }
    }

    private fun MediaCodec.readBlock(output: Int, info: MediaCodec.BufferInfo, onBlock: (ShortBuffer, Int, Int) -> Unit) {
        val bytes = getOutputBuffer(output) ?: return
        bytes.position(info.offset)
        bytes.limit(info.offset + info.size)

        // The decoder knows the real rate: some files declare half of it.
        val decoded = getOutputFormat(output)
        onBlock(
            bytes.slice().order(ByteOrder.nativeOrder()).asShortBuffer(),
            decoded.getInteger(MediaFormat.KEY_SAMPLE_RATE),
            decoded.getInteger(MediaFormat.KEY_CHANNEL_COUNT),
        )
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

    private fun MediaFormat.mimeType(): String = getString(MediaFormat.KEY_MIME).orEmpty()
}
