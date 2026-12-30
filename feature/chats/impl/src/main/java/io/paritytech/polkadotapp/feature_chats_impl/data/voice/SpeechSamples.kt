package io.paritytech.polkadotapp.feature_chats_impl.data.voice

import java.nio.ShortBuffer

internal const val SPEECH_SAMPLE_RATE = 16_000

/** Collects sound of any rate and number of channels as the recognizer wants it: one channel, 16 kHz. */
internal class SpeechSamples {
    private var samples = ShortArray(SPEECH_SAMPLE_RATE * 10)
    private var size = 0

    // The output sample being filled: the average of the input that falls in its time.
    private var sum = 0L
    private var count = 0
    private var phase = 0

    fun add(block: ShortBuffer, sampleRate: Int, channels: Int) {
        while (block.remaining() >= channels) {
            var frame = 0
            repeat(channels) { frame += block.get() }
            addFrame(frame / channels, sampleRate)
        }
    }

    fun toArray(): ShortArray = samples.copyOf(size)

    private fun addFrame(value: Int, sampleRate: Int) {
        sum += value
        count++
        phase += SPEECH_SAMPLE_RATE
        if (phase < sampleRate) return

        val average = (sum / count).toInt().toShort()
        while (phase >= sampleRate) {
            append(average)
            phase -= sampleRate
        }
        sum = 0
        count = 0
    }

    private fun append(sample: Short) {
        if (size == samples.size) samples = samples.copyOf(size * 2)
        samples[size++] = sample
    }
}
