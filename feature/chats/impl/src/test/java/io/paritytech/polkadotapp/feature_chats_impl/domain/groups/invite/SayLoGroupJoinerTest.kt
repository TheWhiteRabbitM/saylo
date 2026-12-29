package io.paritytech.polkadotapp.feature_chats_impl.domain.groups.invite

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.paritytech.polkadotapp.common.data.memory.ComputationalScope
import io.paritytech.polkadotapp.feature_account_api.data.repository.AccountRepository
import io.paritytech.polkadotapp.feature_chats_api.domain.interactors.AddContactUseCase
import io.paritytech.polkadotapp.feature_chats_api.domain.model.Contact
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ContactsRepository
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.SayLoGroupService
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.contextWithPreferences
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.toAccountId
import io.paritytech.polkadotapp.feature_chats_impl.domain.usecase.GetChatPeerContactDataUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SayLoGroupJoinerTest {
    private val link = SayLoGroupLink(owner = "0x" + "a1".repeat(32), token = "0f".repeat(16), groupName = "Friends")
    private val context = contextWithPreferences()
    private val contacts = MutableStateFlow<List<Contact>>(emptyList())
    private val service: SayLoGroupService = mockk {
        coEvery { myId() } returns "0x" + "b2".repeat(32)
        coEvery { askToJoin(any()) } returns Result.success(Unit)
    }
    private val addContact: AddContactUseCase = mockk {
        coEvery { addContactWithChatRequest(any(), any(), any(), any(), any(), any(), any(), any()) } returns Result.success(Unit)
    }
    private val peers: GetChatPeerContactDataUseCase = mockk { coEvery { getPeer(any()) } returns Result.success(mockk(relaxed = true)) }
    private val invites = SayLoGroupInvites(context)

    private val joiner = SayLoGroupJoiner(
        context = context,
        contactsRepository = mockk<ContactsRepository> {
            coEvery { getContact(any()) } answers { contacts.value.firstOrNull() }
            every { subscribeContacts() } returns contacts
        },
        accountRepository = mockk<AccountRepository>(relaxed = true),
        addContactUseCase = addContact,
        getChatPeerContactData = peers,
        groupService = service,
        invites = invites,
    )

    @Test
    fun `an owner we already chat with is asked right away`() = runTest {
        contacts.value = listOf(owner(pending = null))

        assertEquals(SayLoJoinOutcome.ASKED, joiner.join(link).getOrThrow())
        coVerify(exactly = 1) { service.askToJoin(link) }
    }

    @Test
    fun `an unknown owner gets a chat request first and the question once they accept`() = runTest {
        with(UnconfinedComputationalScope()) { joiner.initialize() }
        assertEquals(SayLoJoinOutcome.WAITING_FOR_CHAT, joiner.join(link).getOrThrow())
        contacts.value = listOf(owner(pending = "request"))
        coVerify(exactly = 0) { service.askToJoin(any()) }

        contacts.value = listOf(owner(pending = null))

        coVerify(exactly = 1) { service.askToJoin(link) }
        assertTrue(invites.observe().value.pending.isEmpty())
    }

    @Test
    fun `a waiting question survives a restart`() = runTest {
        joiner.join(link)

        assertEquals(listOf(link), SayLoGroupInvites(context).observe().value.pending.map { it.link })
    }

    @Test
    fun `nothing waits when the chat request could not be prepared`() = runTest {
        coEvery { peers.getPeer(any()) } returns Result.failure(IllegalStateException("offline"))

        assertTrue(joiner.join(link).isFailure)
        assertTrue(invites.observe().value.pending.isEmpty())
    }

    @Test
    fun `our own link and closed chats ask nobody`() = runTest {
        assertEquals(SayLoJoinOutcome.OWN_LINK, joiner.join(link.copy(owner = service.myId())).getOrThrow())

        contacts.value = listOf(owner(pending = null, blocked = true))
        assertEquals(SayLoJoinOutcome.NO_CHAT, joiner.join(link).getOrThrow())
        coVerify(exactly = 0) { service.askToJoin(any()) }
    }

    private fun owner(pending: String?, blocked: Boolean = false): Contact = mockk {
        every { accountId } returns link.owner.toAccountId()
        every { pendingChatRequestId } returns pending
        every { isBlocked } returns blocked
        every { isPeerLeft } returns false
    }

    private class UnconfinedComputationalScope : ComputationalScope, CoroutineScope by CoroutineScope(Dispatchers.Unconfined)
}
