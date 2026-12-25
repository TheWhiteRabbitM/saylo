package io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.voice

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.time.Duration.Companion.seconds

class VoiceWaveformTest {
    @Test
    fun `keeps the loudest moment of every stretch`() {
        assertEquals(listOf(0.5f, 1f), waveformBars(listOf(0.1f, 0.2f, 0.4f, 0f), 2))
    }

    @Test
    fun `stretches a recording shorter than the bars`() {
        assertEquals(listOf(0.5f, 0.5f, 1f, 1f), waveformBars(listOf(0.2f, 0.4f), 4))
    }

    @Test
    fun `silence and unreadable sound are flat`() {
        assertEquals(listOf(0f, 0f), waveformBars(listOf(0f, 0f, 0f), 2))
        assertEquals(listOf(0f, 0f), waveformBars(emptyList(), 2))
    }

    @Test
    fun `shows time as minutes and seconds`() {
        assertEquals("0:07", 7.seconds.asVoiceTime())
        assertEquals("10:00", 600.seconds.asVoiceTime())
    }
}
