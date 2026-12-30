package io.paritytech.polkadotapp.feature_chats_impl.data.voice

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ShortBuffer

class SpeechSamplesTest {
    private val samples = SpeechSamples()

    @Test
    fun `sound already as wanted is untouched`() {
        samples.add(shorts(1, -2, 3), sampleRate = 16_000, channels = 1)
        samples.add(shorts(4), sampleRate = 16_000, channels = 1)

        assertArrayEquals(shortArrayOf(1, -2, 3, 4), samples.toArray())
    }

    @Test
    fun `two channels become one`() {
        samples.add(shorts(10, 20, -10, -30), sampleRate = 16_000, channels = 2)

        assertArrayEquals(shortArrayOf(15, -20), samples.toArray())
    }

    @Test
    fun `a faster recording keeps its length in time`() {
        repeat(10) { samples.add(ShortBuffer.wrap(ShortArray(4_410) { 100 }), sampleRate = 44_100, channels = 1) }

        val result = samples.toArray()
        assertTrue(result.size in 15_998..16_000)
        assertTrue(result.all { it == 100.toShort() })
    }

    @Test
    fun `a slower recording keeps its length in time`() {
        samples.add(shorts(5, 6), sampleRate = 8_000, channels = 1)

        assertArrayEquals(shortArrayOf(5, 5, 6, 6), samples.toArray())
    }

    @Test
    fun `a long recording is kept whole`() {
        samples.add(ShortBuffer.wrap(ShortArray(400_000)), sampleRate = 16_000, channels = 1)

        assertEquals(400_000, samples.toArray().size)
    }

    private fun shorts(vararg values: Int): ShortBuffer = ShortBuffer.wrap(ShortArray(values.size) { values[it].toShort() })
}
