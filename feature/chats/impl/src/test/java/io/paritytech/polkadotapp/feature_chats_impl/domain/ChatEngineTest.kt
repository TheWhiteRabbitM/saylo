package io.paritytech.polkadotapp.feature_chats_impl.domain

import io.paritytech.polkadotapp.feature_chats_impl.domain.security.SayLoSecurityCheck
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.flow
import io.mockk.every
import io.mockk.mockk
import io.paritytech.polkadotapp.common.domain.model.intoAccountId
import io.paritytech.polkadotapp.common.domain.model.requireX25519PublicKey
import io.paritytech.polkadotapp.feature_account_api.domain.model.SharedSecretDerivationDomain
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatId
import io.paritytech.polkadotapp.feature_chats_api.domain.model.Contact
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ContactsRepository
import io.paritytech.polkadotapp.feature_chats_impl.domain.chatDisplay.ChatDisplayGenerator
import io.paritytech.polkadotapp.feature_chats_impl.domain.models.ChatAvatar
import io.paritytech.polkadotapp.feature_chats_impl.domain.models.ChatDisplay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Instant

class ChatEngineTest {
    private val contactsRepository: ContactsRepository = mockk()
    private val chatDisplayGenerator: ChatDisplayGenerator = mockk()

    private val securityCheck: SayLoSecurityCheck = mockk()

    private val chatEngine = ChatEngine(
        chatMessageRepository = mockk(),
        messageLifecycle = mockk(relaxed = true),
        securityCheck = securityCheck,
        chatMessageProcessingRepository = mockk(),
        chatExtensionRegistry = mockk(),
        accountRepository = mockk(),
        contactsRepository = contactsRepository,
        messageRevisionRepository = mockk(),
        dmChatMessageOriginDisplayResolverFactory = mockk(),
        chatDisplayGenerator = chatDisplayGenerator,
        messageSaveProcessors = emptySet(),
        headerRenderers = emptyMap(),
        originConfigurations = emptyMap(),
        chatRoomRepository = mockk(),
        deleteRoomUseCase = mockk(),
    )

    private val contactAccountId = ByteArray(32) { 1 }.intoAccountId()
    private val contact = Contact(
        accountId = contactAccountId,
        username = "alice",
        chatKey = ByteArray(32) { 2 }.requireX25519PublicKey(),
        ourMetaAccountId = 1,
        avatarUrl = null,
        sharedSecretDerivationDomain = SharedSecretDerivationDomain.CHAT,
        addedAt = Instant.fromEpochMilliseconds(0),
    )
    private val contactDisplay = ChatDisplay("alice", ChatAvatar.Account("alice", themeSeed = contactAccountId.value))

    @Test
    fun `contact removed while the chat is observed emits a failure instead of throwing`() = runTest {
        every { contactsRepository.subscribeContact(contactAccountId) } returns flow {
            emit(contact)
            // Lets the combined display be computed before the contact goes away.
            delay(1)
            emit(null)
        }
        every { securityCheck.observeVerified() } returns MutableStateFlow(emptyMap())
        every { securityCheck.isVerified(contact) } returns false
        every { chatDisplayGenerator.observeNicknames() } returns MutableStateFlow(emptyMap())
        every { chatDisplayGenerator.generateAccountChatDisplay(contactAccountId, "alice", null) } returns contactDisplay

        val emissions = chatEngine.observeChatDisplay(ChatId.fromContact(contactAccountId)).take(2).toList()

        assertEquals(2, emissions.size)
        assertSame(contactDisplay, emissions[0].getOrNull())
        assertTrue(emissions[1].exceptionOrNull() is IllegalStateException)
    }
}
