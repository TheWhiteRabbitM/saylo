package io.paritytech.polkadotapp.feature_chats_impl.domain.profile

import io.paritytech.polkadotapp.common.domain.model.AccountId
import io.paritytech.polkadotapp.common.utils.runCancellableCatching
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatId
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessage
import io.paritytech.polkadotapp.feature_chats_impl.domain.ChatEngine
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.hex
import kotlinx.coroutines.flow.first
import timber.log.Timber
import javax.inject.Inject

class SayLoPhotoSender @Inject constructor(
    private val chatEngine: ChatEngine,
    private val photoStore: SayLoPhotoStore,
    private val peerStore: SayLoPeerStore,
) {
    /** Call it after a message to [contact]: sent on its own, the photo would show when it was changed. */
    suspend fun sendPending(contact: AccountId) {
        val pending = photoStore.pendingFor(contact) ?: return
        if (contact.hex() !in peerStore.observe().first()) return

        runCancellableCatching {
            chatEngine.sendUserMessage(
                chatId = ChatId.fromContact(contact),
                content = ChatMessage.Content.Text(SayLoPhotoMessage.encode(pending.photo)),
            )
            photoStore.markAnnounced(contact, pending.revision)
        }.onFailure { Timber.w(it, "Profile photo not queued") }
    }
}
