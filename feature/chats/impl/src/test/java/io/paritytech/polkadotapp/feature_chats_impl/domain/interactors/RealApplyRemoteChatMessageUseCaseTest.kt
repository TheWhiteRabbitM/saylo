package io.paritytech.polkadotapp.feature_chats_impl.domain.interactors

import io.paritytech.polkadotapp.feature_chats_impl.domain.lifecycle.SayLoMessageLifecycle
import io.paritytech.polkadotapp.chains.multiNetwork.ChainRegistry
import io.paritytech.polkadotapp.chains.multiNetwork.KnownChains
import io.paritytech.polkadotapp.chains.multiNetwork.chain.model.Chain
import io.paritytech.polkadotapp.common.domain.model.AccountId
import io.paritytech.polkadotapp.common.domain.model.toDataByteArray
import io.paritytech.polkadotapp.feature_account_api.data.repository.AccountRepository
import io.paritytech.polkadotapp.feature_account_api.domain.model.MetaAccount
import io.paritytech.polkadotapp.feature_chats_api.domain.interactors.ApplyRemoteChatMessageUseCase.MessageForSync
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatId
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessage
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageOrigin
import io.paritytech.polkadotapp.feature_chats_api.domain.model.SyncedMessagePlacement
import io.paritytech.polkadotapp.feature_chats_impl.data.model.toEncodedMessage
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ChatMessageRepository
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ContactsRepository
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ProcessedChatMessageRepository
import io.paritytech.polkadotapp.feature_chats_impl.domain.ChatEngine
import io.paritytech.polkadotapp.feature_chats_impl.domain.ChatMessagePlacement
import io.paritytech.polkadotapp.feature_chats_impl.domain.ChatMessageSaveConflictStrategy
import io.paritytech.polkadotapp.feature_chats_impl.domain.lifecycle.SayLoMessageDeletion
import io.paritytech.polkadotapp.test_shared.any
import io.paritytech.polkadotapp.test_shared.eq
import io.paritytech.polkadotapp.test_shared.whenever
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.mockito.Mockito.anyBoolean
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify

class RealApplyRemoteChatMessageUseCaseTest {
    private val peerAccountId: AccountId = ByteArray(32) { 7 }.toDataByteArray()

    private val chatEngine: ChatEngine = mock(ChatEngine::class.java)
    private val processedChatMessageRepository: ProcessedChatMessageRepository = mock(ProcessedChatMessageRepository::class.java)

    private val chatMessageRepository: ChatMessageRepository = mock(ChatMessageRepository::class.java)
    private val accountRepository: AccountRepository = mock(AccountRepository::class.java)
    private val chainRegistry: ChainRegistry = mock(ChainRegistry::class.java)
    private val knownChains: KnownChains = mock(KnownChains::class.java)

    private val useCase = RealApplyRemoteChatMessageUseCase(
        chatMessageRepository = chatMessageRepository,
        contactsRepository = mock(ContactsRepository::class.java),
        chatEngine = chatEngine,
        accountRepository = accountRepository,
        chainRegistry = chainRegistry,
        knownChains = knownChains,
        processedChatMessageRepository = processedChatMessageRepository,
        messageDeletion = mock(SayLoMessageDeletion::class.java),
        messageLifecycle = mock(SayLoMessageLifecycle::class.java),
    )

    @Test
    fun `synced message is placed by its timestamp`() = runBlocking<Unit> {
        withNewMessageSaved()
        withMessageAlreadyProcessed()

        useCase.apply(
            MessageForSync(
                encoded = encodedIncomingText(),
                peerAccountId = peerAccountId,
                isOutgoing = false,
                status = ChatMessage.Status.NEW,
                order = 42L,
            ),
            SyncedMessagePlacement.BY_TIMESTAMP,
        )

        verify(chatEngine).saveMessage(
            any(),
            eq(ChatMessageSaveConflictStrategy.IGNORE),
            eq(ChatMessagePlacement.ByTimestamp),
            eq(true),
            any(),
        )
    }

    @Test
    fun `restored message that was waiting to go out is not sent again`() = runBlocking<Unit> {
        withOurAccount()
        whenever(chatMessageRepository.getMessageStatuses(any())).thenReturn(emptyMap())
        val saved = mutableListOf<ChatMessage>()
        whenever(chatEngine.saveMessage(any(), any(), any(), anyBoolean(), any())).thenAnswer {
            saved += it.getArgument<ChatMessage>(0)
            false
        }

        useCase.applyIfMissing(restored(ChatMessage.Status.PROCESSING, isOutgoing = true), SyncedMessagePlacement.BY_TIMESTAMP)

        assertEquals(listOf(ChatMessage.Status.DELIVERY_FAILED), saved.map { it.status })
    }

    @Test
    fun `restore leaves a message this phone already has alone`() = runBlocking<Unit> {
        whenever(chatMessageRepository.getMessageStatuses(any())).thenReturn(mapOf(MESSAGE_ID to ChatMessage.Status.IS_READ))

        useCase.applyIfMissing(restored(ChatMessage.Status.NEW), SyncedMessagePlacement.BY_TIMESTAMP)

        verify(chatEngine, never()).saveMessage(any(), any(), any(), anyBoolean(), any())
    }

    private fun restored(status: ChatMessage.Status, isOutgoing: Boolean = false) = MessageForSync(
        encoded = encodedIncomingText(),
        peerAccountId = peerAccountId,
        isOutgoing = isOutgoing,
        status = status,
        order = 1L,
    )

    private suspend fun withOurAccount() {
        val chain = mock(Chain::class.java)
        val account = mock(MetaAccount::class.java)
        whenever(knownChains.people).thenReturn("people")
        whenever(chainRegistry.getChain("people")).thenReturn(chain)
        whenever(accountRepository.getWalletAccount()).thenReturn(account)
        whenever(account.accountIdIn(chain)).thenReturn(ByteArray(32) { 9 }.toDataByteArray())
    }

    private suspend fun withNewMessageSaved() {
        whenever(chatEngine.saveMessage(any(), any(), any(), anyBoolean(), any())).thenReturn(true)
    }

    private suspend fun withMessageAlreadyProcessed() {
        whenever(processedChatMessageRepository.tryMarkProcessed(MESSAGE_ID)).thenReturn(false)
    }

    private fun encodedIncomingText(): ByteArray {
        return ChatMessage(
            id = MESSAGE_ID,
            chatId = ChatId.fromContact(peerAccountId),
            timestamp = 1_000L,
            origin = ChatMessageOrigin.Contact(peerAccountId),
            content = ChatMessage.Content.Text("hi"),
            status = ChatMessage.Status.NEW,
            sortOrder = null,
        ).toEncodedMessage().getOrThrow()
    }

    private companion object {
        const val MESSAGE_ID = "message-id"
    }
}
