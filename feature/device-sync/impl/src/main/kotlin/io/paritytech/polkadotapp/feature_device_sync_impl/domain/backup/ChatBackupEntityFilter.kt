package io.paritytech.polkadotapp.feature_device_sync_impl.domain.backup

import io.paritytech.polkadotapp.common.domain.model.AccountId
import io.paritytech.polkadotapp.feature_device_sync_impl.domain.engine.SyncEntity
import io.paritytech.polkadotapp.feature_device_sync_impl.domain.engine.itemCount

/**
 * Keeps the part of a sync entity that belongs in a backup and concerns an account accepted by [isIncluded].
 * Coins, linked devices and removals only make sense between two live phones, so they never get in.
 */
internal fun SyncEntity.forBackup(isIncluded: (AccountId) -> Boolean): SyncEntity? = when (this) {
    is SyncEntity.ChatsAdded -> SyncEntity.ChatsAdded(contacts.filter(isIncluded))
    is SyncEntity.Messages -> SyncEntity.Messages(messages.filter { isIncluded(it.peerAccountId) })
    is SyncEntity.ChatsBlocked -> SyncEntity.ChatsBlocked(states.filter { isIncluded(it.accountId) })
    is SyncEntity.IncomingRequestsAdded -> SyncEntity.IncomingRequestsAdded(requests.filter { isIncluded(it.peer) })
    is SyncEntity.OutgoingRequestsAdded -> SyncEntity.OutgoingRequestsAdded(requests.filter { isIncluded(it.peer) })
    is SyncEntity.ContactDevicesChanged -> SyncEntity.ContactDevicesChanged(changes.filter { isIncluded(it.device.contactAccountId) })
    is SyncEntity.CoinageMessagesStatusUpdated -> SyncEntity.CoinageMessagesStatusUpdated(payments.filter { isIncluded(it.contactAccountId) })
    is SyncEntity.ChatsSeenStateUpdated -> SyncEntity.ChatsSeenStateUpdated(states.filter { isIncluded(it.contactAccountId) })
    is SyncEntity.Devices,
    is SyncEntity.ChatsRemoved,
    is SyncEntity.CoinsHandedOff,
    is SyncEntity.IncomingRequestsStatusUpdated,
    is SyncEntity.OutgoingRequestsStatusUpdated -> null
}?.takeIf { listOf(it).itemCount() > 0 }
