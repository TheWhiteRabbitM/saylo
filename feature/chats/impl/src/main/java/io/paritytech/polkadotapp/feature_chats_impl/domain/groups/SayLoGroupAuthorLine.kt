package io.paritytech.polkadotapp.feature_chats_impl.domain.groups

import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessage
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageOrigin

/** What other members write is stored with their name on the first line, so that every preview tells who it was. */
internal fun ChatMessage.hasAuthorLine(): Boolean =
    origin is ChatMessageOrigin.Contact && SayLoGroupsExtension.groupIdOf(chatId) != null

internal fun ChatMessage.Content.authorLine(): String? = when (this) {
    is ChatMessage.Content.Text -> text
    is ChatMessage.Content.RichText -> text
    else -> null
}?.substringBefore('\n')

internal fun ChatMessage.Content.withoutAuthorLine(): ChatMessage.Content = when (this) {
    is ChatMessage.Content.Text -> ChatMessage.Content.Text(text.substringAfter('\n'))
    is ChatMessage.Content.RichText -> ChatMessage.Content.RichText(text?.substringAfter('\n')?.ifEmpty { null }, attachments)
    else -> this
}
