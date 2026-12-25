package io.paritytech.polkadotapp.feature_chats_impl.domain.groups

import io.paritytech.polkadotapp.feature_chats_api.domain.model.privacyKey
import io.paritytech.polkadotapp.common.domain.privacy.SayLoPrivacy
import io.paritytech.polkadotapp.common.domain.model.AccountId
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatId
import io.paritytech.polkadotapp.feature_chats_api.domain.model.Contact
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ContactsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import javax.inject.Inject

class GroupsInteractor @Inject constructor(
    private val contactsRepository: ContactsRepository,
    private val groupService: SayLoGroupService,
    private val store: SayLoGroupStore,
    private val privacy: SayLoPrivacy,
) {
    fun observeContacts(): Flow<List<Contact>> = combine(
        contactsRepository.subscribeContacts(),
        contactsRepository.subscribeBlockedContacts(),
    ) { contacts, blocked ->
        val blockedIds = blocked.map { it.accountId }.toSet()
        contacts.filter { it.accountId !in blockedIds }
    }

    fun observeGroups(): Flow<List<SayLoGroup>> = combine(store.observe(), privacy.mode, privacy.hiddenChats) { groups, mode, hidden ->
        groups.values
            .filter { !it.left }
            .filter { privacy.isChatVisible(SayLoGroupsExtension.chatIdFor(it.groupId).privacyKey(), mode, hidden) }
            .sortedBy { it.name.lowercase() }
    }

    suspend fun createGroup(name: String, members: List<AccountId>): Result<ChatId> = groupService.createGroup(name, members)

    suspend fun leaveGroup(groupId: String): Result<Unit> = groupService.leaveGroup(SayLoGroupsExtension.chatIdFor(groupId))
}
