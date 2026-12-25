package io.paritytech.polkadotapp.chains.multiNetwork.connection

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class DeadSocketDetectorTest {
    private val isConnected = MutableStateFlow(true)
    private val activeNetwork = MutableStateFlow<Long?>(null)
    private var probes = 0
    private var events = 0

    @Test
    fun `an answering socket is left alone`() = runTest {
        start { probes++ }

        pass(10.minutes)

        assertEquals(10, probes)
        assertEquals(0, events)
    }

    @Test
    fun `a socket that stops answering is reported`() = runTest {
        start { awaitCancellation() }

        pass(76.seconds)

        assertEquals(1, events)
    }

    @Test
    fun `nothing is probed while disconnected`() = runTest {
        isConnected.value = false
        start { probes++ }

        pass(10.minutes)

        assertEquals(0, probes)
    }

    @Test
    fun `moving to another network is reported once`() = runTest {
        start { }
        activeNetwork.value = WIFI
        pass(5.seconds)
        assertEquals(0, events)

        activeNetwork.value = null
        runCurrent()
        activeNetwork.value = MOBILE
        pass(5.seconds)

        assertEquals(1, events)
    }

    @Test
    fun `the same network coming back is not a move`() = runTest {
        start { }
        activeNetwork.value = WIFI
        pass(5.seconds)

        activeNetwork.value = null
        runCurrent()
        activeNetwork.value = WIFI
        pass(5.seconds)

        assertEquals(0, events)
    }

    private fun TestScope.start(probe: suspend () -> Unit) {
        backgroundScope.launch {
            DeadSocketDetector().deadSocketEvents(isConnected, activeNetwork, probe).collect { events++ }
        }
        runCurrent()
    }

    private fun TestScope.pass(time: Duration) {
        advanceTimeBy(time)
        runCurrent()
    }

    private companion object {
        const val WIFI = 1L
        const val MOBILE = 2L
    }
}
