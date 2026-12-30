package io.paritytech.polkadotapp.feature_chats_impl.data.connection

import kotlinx.coroutines.awaitCancellation
import io.paritytech.polkadotapp.feature_chats_api.domain.chatRequest.ChatRequestServiceCoordinator
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.paritytech.polkadotapp.chains.multiNetwork.ChainRegistry
import io.paritytech.polkadotapp.chains.multiNetwork.KnownChains
import io.paritytech.polkadotapp.chains.multiNetwork.connection.ChainConnection
import io.paritytech.polkadotapp.chains.multiNetwork.connection.RealChainConnectionRefCounter
import io.paritytech.polkadotapp.chains.multiNetwork.connection.requestConnectionEnabled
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
    private val peopleConnection = mockk<ChainConnection>(relaxUnitFun = true)
    private val seen = mutableListOf<Boolean>()
    private val chatRequestServices = mockk<ChatRequestServiceCoordinator> {
        coEvery { runChatRequestServices() } coAnswers { awaitCancellation() }
    }

    private val connection = SayLoLiveConnection(
        contactsRepository = mockk<ContactsRepository> {
            every { subscribeContactsWithChatRequests() } returns MutableStateFlow(emptyList())
        },
        sessionRefCounter = RealContactChatSessionRefCounter(),
        chainConnectionRefCounter = chainRefCounter,
        chainRegistry = mockk<ChainRegistry> { coEvery { getConnection(PEOPLE) } returns peopleConnection },
        knownChains = mockk<KnownChains> { every { people } returns PEOPLE },
        activeInstallationStateProvider = mockk<ActiveInstallationStateProvider> {
            every { observeState() } returns installationState
        },
        chatRequestServices = chatRequestServices,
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
    fun `checking the connection reaches the real one, whoever else is holding it`() = runTest {
        startHolding()
        chainRefCounter.requestConnectionEnabled(PEOPLE, "AnyContactSession")

        connection.ensureAlive()

        coVerify(exactly = 1) { peopleConnection.ensureAlive() }
        assertEquals(listOf(false, true), seen)
    }

    @Test
    fun `a short visit connects the chats and lets go`() = runTest {
        chainRefCounter.shouldConnectionBeEnabled(PEOPLE).onEach { seen += it }.launchIn(backgroundScope)
        runCurrent()

        connection.withChatsConnected { runCurrent() }
        runCurrent()

        assertEquals(listOf(false, true, false), seen)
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
        backgroundScope.launch { connection.hold() }.also { runCurrent() }
    }

    private companion object {
        const val PEOPLE = "people"
    }
}
