package io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.utils

enum class RemainingTimeUnit { MINUTES, HOURS, DAYS }

data class RemainingTime(val value: Int, val unit: RemainingTimeUnit)

private const val SECOND_MS = 1_000L
private const val MINUTE_MS = 60_000L
private const val HOUR_MS = 60 * MINUTE_MS
private const val DAY_MS = 24 * HOUR_MS

/** Rounded up, so a message never shows zero while it is still there. */
fun remainingTime(expiresAt: Long, now: Long): RemainingTime {
    val left = (expiresAt - now).coerceAtLeast(1)

    return when {
        left > DAY_MS -> RemainingTime(left.roundUpTo(DAY_MS), RemainingTimeUnit.DAYS)
        left > HOUR_MS -> RemainingTime(left.roundUpTo(HOUR_MS), RemainingTimeUnit.HOURS)
        else -> RemainingTime(left.roundUpTo(MINUTE_MS), RemainingTimeUnit.MINUTES)
    }
}

/** Countdown of an open view-once message. */
fun secondsLeft(closesAt: Long, now: Long): Int = (closesAt - now).coerceAtLeast(0).roundUpTo(SECOND_MS)

private fun Long.roundUpTo(unit: Long): Int = ((this + unit - 1) / unit).toInt()
