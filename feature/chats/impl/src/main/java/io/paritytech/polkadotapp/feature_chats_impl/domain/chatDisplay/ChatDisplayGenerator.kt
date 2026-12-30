package io.paritytech.polkadotapp.feature_chats_impl.domain.chatDisplay

import io.paritytech.polkadotapp.feature_chats_impl.domain.profile.SayLoNicknameStore
import io.paritytech.polkadotapp.feature_chats_impl.domain.profile.SayLoPhotoStore
import io.paritytech.polkadotapp.common.domain.model.AccountId
import io.paritytech.polkadotapp.feature_chats_api.domain.extension.RoomMetadata
import io.paritytech.polkadotapp.feature_chats_api.domain.username.FallbackUsernameGenerator
import io.paritytech.polkadotapp.feature_chats_impl.domain.models.ChatAvatar
import io.paritytech.polkadotapp.feature_chats_impl.domain.models.ChatDisplay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ChatDisplayGenerator @Inject constructor(
    private val fallbackUsernameGenerator: FallbackUsernameGenerator,
    private val nicknameStore: SayLoNicknameStore,
    private val photoStore: SayLoPhotoStore,
) {
    /** Emits whenever a contact changes the name or the photo they chose. */
    fun observeProfiles(): Flow<Unit> = combine(nicknameStore.observeContactNicknames(), photoStore.observeContactPhotos()) { _, _ -> }

    fun generateAccountChatDisplay(
        accountId: AccountId,
        username: String?,
        avatarUrl: String?,
        verified: Boolean = false,
    ): ChatDisplay {
        val onChainName = username ?: fallbackUsernameGenerator.generateFromAccountId(accountId)
        val nickname = nicknameStore.nicknameOf(accountId)?.takeIf { it != onChainName }
        // The on-chain name stays visible next to a self-chosen nickname so nobody can pose as someone else.
        val shownName = if (nickname != null) "$nickname · $onChainName" else onChainName
        val username = if (verified) "$shownName ✓" else shownName

        val photo = photoStore.photoOf(accountId) ?: avatarUrl
        val avatar = if (photo != null) {
            ChatAvatar.Url(photo)
        } else {
            ChatAvatar.Account(nickname ?: onChainName, themeSeed = accountId.value)
        }

        return ChatDisplay(username, avatar)
    }

    fun applyRoomMetadata(roomMetadata: RoomMetadata, defaultDisplay: ChatDisplay): ChatDisplay {
        val name = roomMetadata.name ?: defaultDisplay.name
        val avatar = roomMetadata.icon?.let(ChatAvatar::Url) ?: defaultDisplay.avatar

        return ChatDisplay(name, avatar)
    }
}
