package io.paritytech.polkadotapp.feature_chats_impl.domain.lifecycle

import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatId
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageId
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageOrigin
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.AlwaysFailCustomContentDecoder
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ChatMessageRepository

internal fun ChatMessageOrigin.isSameAuthorAs(other: ChatMessageOrigin): Boolean = when (this) {
    is ChatMessageOrigin.User -> other is ChatMessageOrigin.User
    is ChatMessageOrigin.Contact -> other is ChatMessageOrigin.Contact && other.contactAccountId == contactAccountId
    is ChatMessageOrigin.Extension -> false
}

/** Ids are chosen by whoever sends a message, so one may name a message that somebody else wrote. */
internal suspend fun ChatMessageRepository.isTakenByAnother(messageId: ChatMessageId, chatId: ChatId, author: ChatMessageOrigin): Boolean {
    val existing = getMessageById(chatId, messageId, AlwaysFailCustomContentDecoder()) ?: return false
    return existing.chatId != chatId || !existing.origin.isSameAuthorAs(author)
}
