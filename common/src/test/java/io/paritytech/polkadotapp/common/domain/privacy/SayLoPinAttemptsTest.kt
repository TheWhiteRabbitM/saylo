package io.paritytech.polkadotapp.common.domain.privacy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SayLoPinAttemptsTest {
    private var now = 1_000L
    private var failures = 0

    @Test
    fun `the first wrong PINs do not wait`() {
        val attempts = create()

        repeat(4) { attempts.attempt { null } }

        assertEquals(0L, attempts.waitMillis())
    }

    @Test
    fun `the fifth wrong PIN makes even the right one wait`() {
        val attempts = create()
        repeat(5) { attempts.attempt { null } }

        assertEquals(30_000L, attempts.waitMillis())
        assertNull(attempts.attempt { SayLoPinKind.MAIN })

        now += 30_000
        assertEquals(SayLoPinKind.MAIN, attempts.attempt { SayLoPinKind.MAIN })
    }

    @Test
    fun `the wait doubles up to fifteen minutes`() {
        val attempts = create()
        val waits = (1..14).map {
            now += attempts.waitMillis()
            attempts.attempt { null }
            attempts.waitMillis()
        }

        assertEquals(listOf(30_000L, 60_000L, 120_000L), waits.subList(4, 7))
        assertEquals(15 * 60_000L, waits.last())
    }

    @Test
    fun `closing the app does not cancel the wait`() {
        val first = create()
        repeat(5) { first.attempt { null } }

        assertEquals(30_000L, create().waitMillis())
    }

    @Test
    fun `the right PIN starts the count again`() {
        val attempts = create()
        repeat(4) { attempts.attempt { null } }
        attempts.attempt { SayLoPinKind.MAIN }
        attempts.attempt { null }

        assertEquals(0L, attempts.waitMillis())
    }

    @Test
    fun `knowing the main PIN does not make trying another one free`() {
        val attempts = create()

        repeat(2) {
            repeat(4) { attempts.attempt { null } }
            attempts.attempt { SayLoPinKind.MAIN }
        }

        assertTrue(attempts.waitMillis() > 0)
    }

    @Test
    fun `the hidden-chats PIN clears the count`() {
        val attempts = create()
        repeat(4) { attempts.attempt { null } }

        attempts.attempt { SayLoPinKind.HIDDEN }

        assertEquals(0, failures)
    }

    private fun create() = SayLoPinAttempts(now = { now }, loadFailures = { failures }, saveFailures = { failures = it })
}
