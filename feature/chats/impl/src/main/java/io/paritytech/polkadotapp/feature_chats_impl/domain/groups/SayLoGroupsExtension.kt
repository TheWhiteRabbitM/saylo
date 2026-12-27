package io.paritytech.polkadotapp.feature_chats_impl.domain.groups

import io.paritytech.polkadotapp.feature_chats_api.domain.extension.ChatExtension
import io.paritytech.polkadotapp.feature_chats_api.domain.extension.ChatExtensionContext
import io.paritytech.polkadotapp.feature_chats_api.domain.extension.DefaultRoomMetadata
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatId
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatVariant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/** Owns the local group rooms so they show in the chat list and open in the regular chat feed. */
class SayLoGroupsExtension @Inject constructor(
    private val store: SayLoGroupStore,
) : ChatExtension {
    companion object {
        const val ID = "SayLoGroups"

        fun chatIdFor(groupId: String): ChatId = ChatId.forExtensionRoom(ID, groupId)

        fun groupIdOf(chatId: ChatId): String? {
            val variant = chatId.chatVariant() as? ChatVariant.Extension ?: return null
            return variant.subRoomId?.takeIf { variant.extensionId == ID }
        }
    }

    override val id = ID

    override val defaultRoomMetadata = DefaultRoomMetadata(name = "Group", icon = null)

    override val activationStateExternallyControlled: Boolean = false

    context(chatExtensionContext: ChatExtensionContext)
    override fun startGlobalWork() = Unit

    override fun supportsAttachments(chatId: ChatId): Boolean = true

    override fun observeUserInputAllowed(chatId: ChatId): Flow<Boolean> {
        val groupId = groupIdOf(chatId)
        return store.observe()
            .map { groups -> groupId != null && groups[groupId]?.left == false }
            .distinctUntilChanged()
    }
}
