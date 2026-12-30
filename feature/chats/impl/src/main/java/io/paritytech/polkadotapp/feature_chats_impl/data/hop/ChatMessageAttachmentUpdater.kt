package io.paritytech.polkadotapp.feature_chats_impl.data.hop

import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.SayLoGroupsExtension
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.SayLoGroupService
import dagger.Lazy
import io.paritytech.polkadotapp.feature_chats_impl.domain.profile.SayLoPhotoLink
import android.net.Uri
import io.paritytech.polkadotapp.common.domain.model.DataByteArray
import io.paritytech.polkadotapp.feature_chats_api.domain.model.Attachment
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatId
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessage
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageId
import io.paritytech.polkadotapp.feature_chats_impl.domain.ChatEngine
import javax.inject.Inject

class ChatMessageAttachmentUpdater @Inject constructor(
    private val chatEngine: ChatEngine,
    private val groupService: Lazy<SayLoGroupService>,
) {
    suspend fun updateSentAttachment(
        chatId: ChatId,
        messageId: ChatMessageId,
        attachment: Attachment.Hosted,
        captionLink: String? = null
    ) {
        val message = chatEngine.awaitMessage(messageId)
        val existingContent = message.content as? ChatMessage.Content.RichText

        val caption = existingContent?.text
        val isGroup = SayLoGroupsExtension.groupIdOf(chatId) != null

        val updatedContent = ChatMessage.Content.RichText(
            text = if (captionLink == null || isGroup) caption else SayLoPhotoLink.addTo(caption, captionLink),
            attachments = listOf(attachment)
        )

        chatEngine.updateMessageContent(chatId, messageId, updatedContent)
        if (isGroup) {
            groupService.get().onAttachmentUploaded(chatId, messageId, attachment)
            chatEngine.updateMessageStatus(messageId, ChatMessage.Status.IS_DELIVERED)
        } else {
            chatEngine.updateMessageStatus(messageId, ChatMessage.Status.NEW)
        }
    }

    suspend fun hasMessage(chatId: ChatId, messageId: ChatMessageId): Boolean = chatEngine.findMessage(chatId, messageId) != null

    suspend fun updateReceivedAttachment(
        chatId: ChatId,
        messageId: ChatMessageId,
        identifier: DataByteArray,
        uri: Uri
    ) {
        val message = chatEngine.awaitMessage(messageId)
        val existingContent = message.content as? ChatMessage.Content.RichText ?: return

        val updatedAttachments = existingContent.attachments.map { existing ->
            if (existing is Attachment.Hosted && existing.identifier == identifier) {
                existing.copy(uri = uri)
            } else {
                existing
            }
        }

        val updatedContent = ChatMessage.Content.RichText(
            text = existingContent.text,
            attachments = updatedAttachments
        )

        chatEngine.updateMessageContent(chatId, messageId, updatedContent)
    }
}
