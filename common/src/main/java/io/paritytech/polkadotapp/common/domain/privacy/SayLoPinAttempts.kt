package io.paritytech.polkadotapp.common.domain.privacy

/**
 * Makes guessing a PIN slow: after [FREE_ATTEMPTS] wrong ones every further try waits, twice as long each time.
 * [loadFailures] and [saveFailures] keep the count across restarts. [now] must not follow the phone's date.
 */
class SayLoPinAttempts(
    private val now: () -> Long,
    private val loadFailures: () -> Int,
    private val saveFailures: (Int) -> Unit,
) {
    // The clock starts again with the phone, so after a restart the last wait is served from the beginning.
    private var blockedUntil = now() + waitAfter(loadFailures())

    @Synchronized
    fun waitMillis(): Long = (blockedUntil - now()).coerceAtLeast(0)

    /** Runs [check] unless a wait is on, and counts how it went. */
    @Synchronized
    fun attempt(check: () -> Boolean): Boolean {
        if (waitMillis() > 0) return false
        // Counted before the check, or closing the app halfway would make the try free.
        val failures = loadFailures() + 1
        saveFailures(failures)

        if (check()) {
            saveFailures(0)
            blockedUntil = now()
            return true
        }

        blockedUntil = now() + waitAfter(failures)
        return false
    }

    private fun waitAfter(failures: Int): Long {
        if (failures < FREE_ATTEMPTS) return 0
        val doublings = (failures - FREE_ATTEMPTS).coerceAtMost(MAX_DOUBLINGS)
        return (FIRST_WAIT_MILLIS shl doublings).coerceAtMost(MAX_WAIT_MILLIS)
    }

    private companion object {
        const val FREE_ATTEMPTS = 5
        const val FIRST_WAIT_MILLIS = 30_000L
        const val MAX_WAIT_MILLIS = 15 * 60_000L
        const val MAX_DOUBLINGS = 10
    }
}
