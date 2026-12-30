package io.paritytech.polkadotapp.common.domain.privacy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SayLoPinAttemptsTest {
    private var now = 1_000L
    private var failures = 0

    @Test
    fun `the first wrong PINs do not wait`() {
        val attempts = create()

        repeat(4) { attempts.attempt { false } }

        assertEquals(0L, attempts.waitMillis())
    }

    @Test
    fun `the fifth wrong PIN makes even the right one wait`() {
        val attempts = create()
        repeat(5) { attempts.attempt { false } }

        assertEquals(30_000L, attempts.waitMillis())
        assertFalse(attempts.attempt { true })

        now += 30_000
        assertTrue(attempts.attempt { true })
    }

    @Test
    fun `the wait doubles up to fifteen minutes`() {
        val attempts = create()
        val waits = (1..14).map {
            now += attempts.waitMillis()
            attempts.attempt { false }
            attempts.waitMillis()
        }

        assertEquals(listOf(30_000L, 60_000L, 120_000L), waits.subList(4, 7))
        assertEquals(15 * 60_000L, waits.last())
    }

    @Test
    fun `closing the app does not cancel the wait`() {
        val first = create()
        repeat(5) { first.attempt { false } }

        assertEquals(30_000L, create().waitMillis())
    }

    @Test
    fun `the right PIN starts the count again`() {
        val attempts = create()
        repeat(4) { attempts.attempt { false } }
        attempts.attempt { true }
        attempts.attempt { false }

        assertEquals(0L, attempts.waitMillis())
    }

    private fun create() = SayLoPinAttempts(now = { now }, loadFailures = { failures }, saveFailures = { failures = it })
}
