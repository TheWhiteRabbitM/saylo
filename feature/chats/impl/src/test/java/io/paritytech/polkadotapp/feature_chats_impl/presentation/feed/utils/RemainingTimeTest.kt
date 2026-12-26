package io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.utils

import org.junit.Assert.assertEquals
import org.junit.Test

private const val MINUTE = 60_000L
private const val HOUR = 60 * MINUTE

class RemainingTimeTest {
    @Test
    fun `a full timer shows its own length`() {
        assertEquals(RemainingTime(60, RemainingTimeUnit.MINUTES), remainingTime(HOUR, now = 0))
        assertEquals(RemainingTime(24, RemainingTimeUnit.HOURS), remainingTime(24 * HOUR, now = 0))
        assertEquals(RemainingTime(7, RemainingTimeUnit.DAYS), remainingTime(7 * 24 * HOUR, now = 0))
    }

    @Test
    fun `an expired message still shows one minute until it is removed`() {
        assertEquals(RemainingTime(1, RemainingTimeUnit.MINUTES), remainingTime(0, now = 5 * MINUTE))
    }

    @Test
    fun `the countdown rounds up and stops at zero`() {
        assertEquals(10, secondsLeft(closesAt = 10_000, now = 0))
        assertEquals(1, secondsLeft(closesAt = 10_000, now = 9_999))
        assertEquals(0, secondsLeft(closesAt = 10_000, now = 12_000))
    }
}
