package io.paritytech.polkadotapp.feature_chats_impl.domain.originDisplay

import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageOrigin
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.SayLoGroupNames
import io.paritytech.polkadotapp.feature_chats_impl.domain.models.ChatAvatar
import io.paritytech.polkadotapp.feature_chats_impl.domain.models.MessageOriginDisplay

/** In a group each author has their own name, instead of the name of the chat. */
class GroupMessageOriginDisplayResolver(
    private val names: SayLoGroupNames,
    private val roomResolver: MessageOriginDisplayResolver,
) : MessageOriginDisplayResolver {
    override fun displayOf(messageOrigin: ChatMessageOrigin): MessageOriginDisplay = when (messageOrigin) {
        is ChatMessageOrigin.Contact -> {
            val name = names.cachedNameOf(messageOrigin.contactAccountId)
            MessageOriginDisplay(name, ChatAvatar.Account(name, messageOrigin.contactAccountId.value))
        }

        is ChatMessageOrigin.Extension,
        ChatMessageOrigin.User -> roomResolver.displayOf(messageOrigin)
    }
}
