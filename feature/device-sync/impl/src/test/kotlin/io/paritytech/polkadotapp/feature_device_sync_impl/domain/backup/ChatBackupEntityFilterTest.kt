package io.paritytech.polkadotapp.feature_device_sync_impl.domain.backup

import io.paritytech.polkadotapp.common.domain.model.toDataByteArray
import io.paritytech.polkadotapp.feature_chats_api.domain.interactors.ApplyRemoteChatMessageUseCase.MessageForSync
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessage
import io.paritytech.polkadotapp.feature_device_sync_impl.domain.engine.SyncEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChatBackupEntityFilterTest {
    private val shown = ByteArray(32) { 1 }.toDataByteArray()
    private val hidden = ByteArray(32) { 2 }.toDataByteArray()

    @Test
    fun `hidden contacts and their messages stay out`() {
        val contacts = SyncEntity.ChatsAdded(listOf(shown, hidden)).forBackup { it == shown } as SyncEntity.ChatsAdded
        val messages = SyncEntity.Messages(listOf(messageWith(shown), messageWith(hidden))).forBackup { it == shown } as SyncEntity.Messages

        assertEquals(listOf(shown), contacts.contacts)
        assertEquals(listOf(shown), messages.messages.map { it.peerAccountId })
    }

    @Test
    fun `entities left empty are dropped`() {
        assertNull(SyncEntity.ChatsAdded(listOf(hidden)).forBackup { it == shown })
    }

    @Test
    fun `coins and removals never get in`() {
        assertNull(SyncEntity.CoinsHandedOff(emptyList()).forBackup { true })
        assertNull(SyncEntity.ChatsRemoved(listOf(shown)).forBackup { true })
    }

    private fun messageWith(peer: io.paritytech.polkadotapp.common.domain.model.AccountId) = MessageForSync(
        encoded = ByteArray(1),
        peerAccountId = peer,
        isOutgoing = false,
        status = ChatMessage.Status.NEW,
        order = 1L,
    )
}
