package io.paritytech.polkadotapp.feature_device_sync_impl.domain.engine

import io.paritytech.polkadotapp.common.domain.model.AccountId
import kotlin.time.Instant

/** Keeps hidden chats on this phone: a linked computer shows whatever it is given to anyone who opens it. */
class ShownChatsCollector(
    private val collector: SyncEntityCollector,
    private val isShown: (AccountId) -> Boolean,
) : SyncEntityCollector {
    override suspend fun collect(checkpoint: Instant): List<SyncEntity> {
        return collector.collect(checkpoint).mapNotNull { it.onlyWith(isShown) }
    }
}

/** What is not about a chat, or only names a request the other device already has, passes as it is. */
internal fun SyncEntity.onlyWith(isShown: (AccountId) -> Boolean): SyncEntity? = when (this) {
    is SyncEntity.ChatsAdded -> SyncEntity.ChatsAdded(contacts.filter(isShown))
    is SyncEntity.ChatsRemoved -> SyncEntity.ChatsRemoved(contacts.filter(isShown))
    is SyncEntity.Messages -> SyncEntity.Messages(messages.filter { isShown(it.peerAccountId) })
    is SyncEntity.ChatsBlocked -> SyncEntity.ChatsBlocked(states.filter { isShown(it.accountId) })
    is SyncEntity.IncomingRequestsAdded -> SyncEntity.IncomingRequestsAdded(requests.filter { isShown(it.peer) })
    is SyncEntity.OutgoingRequestsAdded -> SyncEntity.OutgoingRequestsAdded(requests.filter { isShown(it.peer) })
    is SyncEntity.ContactDevicesChanged -> SyncEntity.ContactDevicesChanged(changes.filter { isShown(it.device.contactAccountId) })
    is SyncEntity.CoinageMessagesStatusUpdated -> SyncEntity.CoinageMessagesStatusUpdated(payments.filter { isShown(it.contactAccountId) })
    is SyncEntity.ChatsSeenStateUpdated -> SyncEntity.ChatsSeenStateUpdated(states.filter { isShown(it.contactAccountId) })
    is SyncEntity.Devices,
    is SyncEntity.CoinsHandedOff,
    is SyncEntity.IncomingRequestsStatusUpdated,
    is SyncEntity.OutgoingRequestsStatusUpdated -> this
}.takeIf { listOf(it).itemCount() > 0 }
