package io.paritytech.polkadotapp.feature_chats_impl.data.connection

import io.mockk.every
import io.mockk.mockk
import io.paritytech.polkadotapp.chains.multiNetwork.KnownChains
import io.paritytech.polkadotapp.chains.multiNetwork.connection.RealChainConnectionRefCounter
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ContactsRepository
import io.paritytech.polkadotapp.feature_chats_impl.domain.sessions.RealContactChatSessionRefCounter
import io.paritytech.polkadotapp.feature_device_sync_api.domain.activeInstallation.ActiveInstallationState
import io.paritytech.polkadotapp.feature_device_sync_api.domain.activeInstallation.ActiveInstallationStateProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SayLoLiveConnectionTest {
    private val chainRefCounter = RealChainConnectionRefCounter()
    private val installationState = MutableStateFlow(ActiveInstallationState.THIS_INSTALLATION)
    private val refreshes = MutableStateFlow(0)
    private val seen = mutableListOf<Boolean>()

    private val connection = SayLoLiveConnection(
        contactsRepository = mockk<ContactsRepository> {
            every { subscribeContactsWithChatRequests() } returns MutableStateFlow(emptyList())
        },
        sessionRefCounter = RealContactChatSessionRefCounter(),
        chainConnectionRefCounter = chainRefCounter,
        knownChains = mockk<KnownChains> { every { people } returns PEOPLE },
        activeInstallationStateProvider = mockk<ActiveInstallationStateProvider> {
            every { observeState() } returns installationState
        },
    )

    @Test
    fun `keeps the chain connected until it is stopped`() = runTest {
        val job = startHolding()
        advanceTimeBy(60 * 60 * 1000L)
        assertEquals(listOf(false, true), seen)

        job.cancel()
        runCurrent()
        assertEquals(listOf(false, true, false), seen)
    }

    @Test
    fun `a refresh drops the connection and opens a new one`() = runTest {
        startHolding()

        refreshes.value = 1
        runCurrent()
        assertEquals(listOf(false, true, false), seen)

        advanceTimeBy(3_000L)
        assertEquals(listOf(false, true, false, true), seen)
    }

    @Test
    fun `lets go when another installation takes over`() = runTest {
        startHolding()

        installationState.value = ActiveInstallationState.NOT_THIS_INSTALLATION
        runCurrent()
        assertEquals(listOf(false, true, false), seen)
    }

    private fun TestScope.startHolding() = run {
        chainRefCounter.shouldConnectionBeEnabled(PEOPLE).onEach { seen += it }.launchIn(backgroundScope)
        runCurrent()
        backgroundScope.launch { connection.hold(refreshes) }.also { runCurrent() }
    }

    private companion object {
        const val PEOPLE = "people"
    }
}
