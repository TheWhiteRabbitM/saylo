package io.paritytech.polkadotapp.feature_chats_impl.domain.groups

import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.invite.SayLoGroupInvite
import io.paritytech.polkadotapp.feature_chats_impl.data.notifications.ChatNotificationPublisher
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.invite.SayLoJoinRequest
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.invite.SayLoGroupLink
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.invite.SayLoGroupInvites
import io.paritytech.polkadotapp.feature_chats_impl.domain.pinned.SayLoPinnedChats
import io.paritytech.polkadotapp.feature_chats_impl.domain.profile.SayLoPeerStore
import io.paritytech.polkadotapp.feature_chats_impl.domain.profile.SayLoPhotoStore
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import io.paritytech.polkadotapp.feature_chats_api.domain.model.privacyKey
import io.paritytech.polkadotapp.common.domain.privacy.SayLoPrivacy
import io.paritytech.polkadotapp.common.domain.model.AccountId
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatId
import io.paritytech.polkadotapp.feature_chats_api.domain.model.Contact
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ContactsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import javax.inject.Inject

class GroupsInteractor @Inject internal constructor(
    private val contactsRepository: ContactsRepository,
    private val groupService: SayLoGroupService,
    private val store: SayLoGroupStore,
    private val names: SayLoGroupNames,
    private val privacy: SayLoPrivacy,
    private val peerStore: SayLoPeerStore,
    private val photoStore: SayLoPhotoStore,
    private val pinnedChats: SayLoPinnedChats,
    private val invites: SayLoGroupInvites,
    private val notifications: ChatNotificationPublisher,
) {
    fun observeContacts(): Flow<List<Contact>> = combine(
        contactsRepository.subscribeContacts(),
        contactsRepository.subscribeBlockedContacts(),
    ) { contacts, blocked ->
        val blockedIds = blocked.map { it.accountId }.toSet()
        contacts.filter { it.accountId !in blockedIds }
    }

    fun observeSayLoPeers(): Flow<Set<String>> = peerStore.observe()

    fun observeGroups(): Flow<List<SayLoGroup>> = combine(store.observe(), privacy.mode, privacy.hiddenChats) { groups, mode, hidden ->
        groups.values
            .filter { !it.left || it.removed }
            .filter { privacy.isChatVisible(SayLoGroupsExtension.chatIdFor(it.groupId).privacyKey(), mode, hidden) }
            .sortedBy { it.name.lowercase() }
    }

    suspend fun createGroup(name: String, members: List<AccountId>): Result<ChatId> = groupService.createGroup(name, members)

    fun observeGroup(groupId: String): Flow<SayLoGroup?> = store.observe().map { it[groupId] }.distinctUntilChanged()

    suspend fun changeGroup(groupId: String, name: String, added: Set<String>, removed: Set<String>): Result<Unit> =
        groupService.changeGroup(groupId, name, added, removed)

    suspend fun setGroupDescription(groupId: String, description: String): Result<Unit> =
        groupService.setGroupDescription(groupId, description)

    suspend fun dissolveGroup(groupId: String): Result<Unit> {
        val chatId = SayLoGroupsExtension.chatIdFor(groupId)
        return groupService.dissolveGroup(chatId).onSuccess {
            pinnedChats.unpin(chatId)
            turnOffInviteLink(groupId)
        }
    }

    /** Null when there is no active link, or the group is no longer ours. */
    fun observeInviteLink(groupId: String): Flow<String?> = combine(store.observe(), invites.observe()) { groups, invites ->
        val group = groups[groupId]?.takeIf { it.isOurs() } ?: return@combine null
        invites.tokens[groupId]?.let { SayLoGroupLink(myId(), it, group.name).toWebUrl() }
    }.distinctUntilChanged()

    suspend fun createInviteLink(groupId: String): Result<Unit> = groupService.createInviteLink(groupId)

    /** Closing the link to new joiners also dismisses the requests still waiting. */
    fun turnOffInviteLink(groupId: String) {
        val chatId = SayLoGroupsExtension.chatIdFor(groupId)
        invites.observe().value.requests
            .filter { it.groupId == groupId }
            .forEach { notifications.cancelJoinRequest(chatId, it.member) }
        invites.removeToken(groupId)
    }

    fun observeJoinRequests(): Flow<List<Pair<SayLoJoinRequest, SayLoGroup>>> = combine(observeGroups(), invites.observe()) { groups, invites ->
        val ours = groups.filter { it.isOurs() }.associateBy { it.groupId }
        invites.requests.mapNotNull { request ->
            ours[request.groupId]?.takeIf { request.member !in it.members }?.let { request to it }
        }
    }.distinctUntilChanged()

    suspend fun acceptJoinRequest(request: SayLoJoinRequest): Result<Unit> =
        groupService.changeGroup(request.groupId, name = "", added = setOf(request.member), removed = emptySet()).onSuccess {
            invites.removeRequest(request)
            notifications.cancelJoinRequest(SayLoGroupsExtension.chatIdFor(request.groupId), request.member)
        }

    fun declineJoinRequest(request: SayLoJoinRequest) {
        invites.decline(request)
        notifications.cancelJoinRequest(SayLoGroupsExtension.chatIdFor(request.groupId), request.member)
    }

    fun observeGroupInvites(): Flow<List<SayLoGroupInvite>> = combine(invites.observe(), privacy.mode, privacy.hiddenChats) { state, mode, hidden ->
        state.received.filter { privacy.isChatVisible(ChatId.fromContact(it.inviter.toAccountId()).privacyKey(), mode, hidden) }
    }.distinctUntilChanged()

    suspend fun acceptGroupInvite(groupId: String): Result<Unit> =
        groupService.acceptInvite(groupId).onSuccess { notifications.cancelGroupInvite(groupId) }

    suspend fun refuseGroupInvite(groupId: String): Result<Unit> =
        groupService.refuseInvite(groupId).onSuccess { notifications.cancelGroupInvite(groupId) }

    private suspend fun SayLoGroup.isOurs(): Boolean = !left && owner == myId()

    suspend fun myId(): String = groupService.myId()

    suspend fun nameOf(member: String): String = names.nameOf(member.toAccountId())

    fun photoOf(member: String): String? = photoStore.photoOf(member.toAccountId())

    suspend fun leaveGroup(groupId: String): Result<Unit> {
        val chatId = SayLoGroupsExtension.chatIdFor(groupId)
        return groupService.leaveGroup(chatId).onSuccess { pinnedChats.unpin(chatId) }
    }
}
