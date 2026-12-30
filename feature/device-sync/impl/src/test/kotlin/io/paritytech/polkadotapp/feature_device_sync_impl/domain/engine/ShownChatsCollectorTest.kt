package io.paritytech.polkadotapp.feature_device_sync_impl.domain.engine

import io.paritytech.polkadotapp.common.domain.model.AccountId
import io.paritytech.polkadotapp.common.domain.model.toDataByteArray
import io.paritytech.polkadotapp.feature_chats_api.domain.interactors.ApplyRemoteChatMessageUseCase.MessageForSync
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.time.Instant

class ShownChatsCollectorTest {
    private val shown = ByteArray(32) { 1 }.toDataByteArray()
    private val hidden = ByteArray(32) { 2 }.toDataByteArray()

    @Test
    fun `hidden chats stay on the phone`() = runBlocking<Unit> {
        val collected = collect(
            SyncEntity.ChatsAdded(listOf(shown, hidden)),
            SyncEntity.Messages(listOf(messageWith(shown), messageWith(hidden))),
            SyncEntity.ChatsRemoved(listOf(hidden)),
        )

        assertEquals(2, collected.size)
        assertEquals(listOf(shown), (collected[0] as SyncEntity.ChatsAdded).contacts)
        assertEquals(listOf(shown), (collected[1] as SyncEntity.Messages).messages.map { it.peerAccountId })
    }

    @Test
    fun `a removed chat is told to the other device`() = runBlocking<Unit> {
        val collected = collect(SyncEntity.ChatsRemoved(listOf(shown)))

        assertEquals(listOf(shown), (collected.single() as SyncEntity.ChatsRemoved).contacts)
    }

    private suspend fun collect(vararg entities: SyncEntity): List<SyncEntity> {
        val collector = object : SyncEntityCollector {
            override suspend fun collect(checkpoint: Instant): List<SyncEntity> = entities.toList()
        }
        return ShownChatsCollector(collector, isShown = { it == shown }).collect(Instant.fromEpochMilliseconds(0))
    }

    private fun messageWith(peer: AccountId) = MessageForSync(
        encoded = ByteArray(1),
        peerAccountId = peer,
        isOutgoing = false,
        status = ChatMessage.Status.NEW,
        order = 1L,
    )
}
