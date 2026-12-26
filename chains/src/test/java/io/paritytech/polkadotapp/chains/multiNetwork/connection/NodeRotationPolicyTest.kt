package io.paritytech.polkadotapp.chains.multiNetwork.connection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NodeRotationPolicyTest {
    private val policy = NodeRotationPolicy()

    @Test
    fun `every failed node in a row waits longer, up to a limit`() {
        assertEquals(listOf(3, 4, 5, 6, 7, 8, 8), List(7) { attemptsUntilRotation() })
    }

    @Test
    fun `a successful connection starts over`() {
        repeat(4) { attemptsUntilRotation() }
        policy.onConnected()

        assertEquals(3, attemptsUntilRotation())
    }

    @Test
    fun `no node is blamed while there is no network`() {
        assertFalse(policy.shouldRotate(attempt = 20, isNetworkAvailable = false))
        assertTrue(policy.shouldRotate(attempt = 3, isNetworkAvailable = true))
    }

    private fun attemptsUntilRotation() = generateSequence(1) { it + 1 }.first { policy.shouldRotate(it, isNetworkAvailable = true) }
}
