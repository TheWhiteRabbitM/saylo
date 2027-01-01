package io.paritytech.polkadotapp.lightclient

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import uniffi.truapi_provider.ChainHealth
import uniffi.truapi_provider.ChainLifecycle
import uniffi.truapi_provider.ChainPeers
import uniffi.truapi_provider.ChainPhase
import kotlin.time.Duration.Companion.minutes

private const val PEOPLE = "people"

@OptIn(ExperimentalCoroutinesApi::class)
class RunningChainsTest {
    private val events = mutableListOf<String>()

    @Test
    fun `a chain used again soon is not restarted`() = runTest {
        val chains = chains()
        chains.acquire(PEOPLE)
        chains.release(PEOPLE)
        advanceTimeBy(2.minutes)

        chains.acquire(PEOPLE)
        advanceTimeBy(10.minutes)

        assertEquals(listOf("start"), events)
        assertEquals(setOf(PEOPLE), chains.running)
    }

    @Test
    fun `an unused chain is saved and then stopped`() = runTest {
        val chains = chains()
        chains.acquire(PEOPLE)
        chains.release(PEOPLE)
        advanceTimeBy(4.minutes)

        assertEquals(listOf("start", "save", "stop"), events)
        assertTrue(chains.running.isEmpty())
    }

    @Test
    fun `a chain taken again while it is being saved keeps running`() = runTest {
        val saving = CompletableDeferred<Unit>()
        val chains = chains(onSave = { saving.await() })
        chains.acquire(PEOPLE)
        chains.release(PEOPLE)
        advanceTimeBy(4.minutes)

        chains.acquire(PEOPLE)
        saving.complete(Unit)
        runCurrent()

        assertEquals(listOf("start", "save"), events)
    }

    @Test
    fun `a chain with another user stays`() = runTest {
        val chains = chains()
        chains.acquire(PEOPLE)
        chains.acquire(PEOPLE)
        chains.release(PEOPLE)
        advanceTimeBy(10.minutes)

        assertEquals(listOf("start"), events)
    }

    @Test
    fun `a synced chain waits for somebody to exchange messages with`() = runTest {
        val lifecycle = MutableStateFlow<ChainLifecycle?>(null)
        val waiting = launch { lifecycle.awaitUsable(carriesMessages = true) }
        lifecycle.value = ready(messagePeers = 0u)
        runCurrent()
        assertFalse(waiting.isCompleted)

        lifecycle.value = ready(messagePeers = 1u)
        runCurrent()
        assertTrue(waiting.isCompleted)
    }

    @Test
    fun `a chain without message peers is usable in the end`() = runTest {
        val waiting = launch { MutableStateFlow(ready(messagePeers = 0u)).awaitUsable(carriesMessages = true) }
        advanceTimeBy(1.minutes)

        assertTrue(waiting.isCompleted)
    }

    private fun TestScope.chains(onSave: suspend () -> Unit = {}) = RunningChains(
        scope = backgroundScope,
        keepFor = 3.minutes,
        hold = {
            events += "start"
            object : ChainHold {
                override val lifecycle = MutableStateFlow<ChainLifecycle?>(null)

                override fun release() {
                    events += "stop"
                }
            }
        },
        beforeStop = {
            events += "save"
            onSave()
        },
    )

    private fun ready(messagePeers: UInt) = ChainLifecycle(
        phase = ChainPhase.Ready,
        peers = ChainPeers(blockAnnounces = 3u, transactions = 3u, grandpa = 3u, statement = messagePeers),
        health = ChainHealth.Ok,
    )
}
