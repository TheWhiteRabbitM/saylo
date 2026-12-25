package io.paritytech.polkadotapp.feature_chats_impl.domain.lifecycle

import android.content.Context
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import io.paritytech.polkadotapp.common.utils.runCancellableCatching
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatId
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessage
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageId
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageOrigin
import io.paritytech.polkadotapp.feature_chats_api.domain.model.isUser
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.AlwaysFailCustomContentDecoder
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ChatMessageRepository
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.FileDownloadRepository
import io.paritytech.polkadotapp.feature_chats_impl.domain.ChatEngine
import io.paritytech.polkadotapp.feature_chats_impl.domain.profile.SayLoMessageMeta
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton
import io.paritytech.polkadotapp.common.R as RCommon

/**
 * The protocol has no "delete", so a deletion travels as an edit with a hidden mark: SayLo removes the message,
 * the Polkadot app shows the replacement text instead.
 */
@Singleton
class SayLoMessageDeletion @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val chatEngine: Lazy<ChatEngine>,
    private val chatMessageRepository: ChatMessageRepository,
    private val fileDownloadRepository: FileDownloadRepository,
    private val lifecycle: SayLoMessageLifecycle,
) {
    /** Edits still on their way are kept: dropping them would leave the other person with the old text. */
    suspend fun deleteForMe(chatId: ChatId, messageId: ChatMessageId): Result<Unit> = runCancellableCatching {
        val message = chatEngine.get().findMessage(chatId, messageId) ?: return@runCancellableCatching
        deleteLocally(message) { edit -> !edit.isWaitingForDelivery() }
    }

    suspend fun deleteForEveryone(chatId: ChatId, messageId: ChatMessageId): Result<Unit> = runCancellableCatching {
        val message = chatEngine.get().findMessage(chatId, messageId) ?: return@runCancellableCatching
        require(message.origin.isUser() && message.isDeletable()) { "Only our own messages can be deleted for everyone" }

        val replacement = SayLoMessageMeta.append(
            text = context.getString(RCommon.string.message_deleted),
            meta = mapOf(SayLoMessageMeta.DELETED to "1"),
        )
        // Sent first: if the app dies in between, the message is still here and can be deleted again.
        chatEngine.get().sendUserMessage(
            chatId = chatId,
            content = ChatMessage.Content.Edited(messageId, ChatMessage.Content.RichText(replacement, emptyList())),
        )
        deleteLocally(message) { true }
    }

    /** Returns false when [edited] is an ordinary edit. */
    suspend fun onEditReceived(chatId: ChatId, edited: ChatMessage.Content.Edited, editor: ChatMessageOrigin): Boolean {
        val meta = edited.content.text?.let(SayLoMessageMeta::extract)
        if (meta?.containsKey(SayLoMessageMeta.DELETED) != true) return false

        onDeletionReceived(chatId, edited.messageId, editor)
        return true
    }

    suspend fun onDeletionReceived(chatId: ChatId, messageId: ChatMessageId, editor: ChatMessageOrigin) {
        val message = chatEngine.get().findMessage(chatId, messageId)
        when {
            message == null -> lifecycle.awaitDeletion(chatId, messageId, author = editor)
            message.origin.isSameAuthorAs(editor) && message.isDeletable() -> deleteLocally(message) { true }
            else -> Timber.w("Deletion of $messageId ignored: not sent by its author")
        }
    }

    private suspend fun deleteLocally(message: ChatMessage, shouldDeleteEdit: (ChatMessage) -> Boolean) {
        val edits = chatMessageRepository.getMessages(message.chatId, AlwaysFailCustomContentDecoder())
            .filter { (it.content as? ChatMessage.Content.Edited)?.messageId == message.id && !it.isDeletionMark() }
            .filter(shouldDeleteEdit)

        fileDownloadRepository.cancel(message.id)
        lifecycle.deleteNow(edits + message)
    }

    private fun ChatMessage.isDeletionMark(): Boolean {
        val text = (content as? ChatMessage.Content.Edited)?.content?.text ?: return false
        return SayLoMessageMeta.extract(text)?.containsKey(SayLoMessageMeta.DELETED) == true
    }

    private fun ChatMessageOrigin.isSameAuthorAs(other: ChatMessageOrigin): Boolean = when (this) {
        is ChatMessageOrigin.User -> other is ChatMessageOrigin.User
        is ChatMessageOrigin.Contact -> other is ChatMessageOrigin.Contact && other.contactAccountId == contactAccountId
        is ChatMessageOrigin.Extension -> false
    }
}

internal fun ChatMessage.isDeletable(): Boolean = content is ChatMessage.Content.Text || content is ChatMessage.Content.RichText

/** Removing one of our messages before the other side has it takes it out of the pending delivery too. */
internal fun ChatMessage.isWaitingForDelivery(): Boolean = origin.isUser() && when (status) {
    ChatMessage.Status.NEW,
    ChatMessage.Status.PROCESSING,
    ChatMessage.Status.IS_SENT -> true

    ChatMessage.Status.IS_DELIVERED,
    ChatMessage.Status.IS_READ,
    ChatMessage.Status.DELIVERY_FAILED -> false
}
