package io.paritytech.polkadotapp.chains.multiNetwork.connection

private const val ATTEMPTS_PER_NODE = 3
private const val MAX_EXTRA_ATTEMPTS = 5

/**
 * Decides when a node that doesn't answer is swapped for another one.
 *
 * A swap restarts the SDK's exponential backoff, so each failed node in a row is given one more attempt than the
 * one before. Without it an unreachable network means a new attempt about every second, for hours.
 */
internal class NodeRotationPolicy {
    private var failedNodes = 0

    fun onConnected() {
        failedNodes = 0
    }

    fun shouldRotate(attempt: Int, isNetworkAvailable: Boolean): Boolean {
        // Without a network no node can answer; the connection resumes as soon as it is back.
        if (!isNetworkAvailable || attempt < ATTEMPTS_PER_NODE + failedNodes.coerceAtMost(MAX_EXTRA_ATTEMPTS)) return false

        failedNodes++
        return true
    }
}
