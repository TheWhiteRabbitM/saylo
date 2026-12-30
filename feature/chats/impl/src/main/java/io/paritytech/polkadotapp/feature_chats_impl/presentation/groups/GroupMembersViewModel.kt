package io.paritytech.polkadotapp.feature_chats_impl.presentation.groups

import io.paritytech.polkadotapp.common.utils.combineToPair
import io.paritytech.polkadotapp.common.presentation.sharing.SharingManager
import androidx.compose.runtime.Immutable
import dagger.hilt.android.lifecycle.HiltViewModel
import io.paritytech.polkadotapp.common.domain.model.AccountId
import io.paritytech.polkadotapp.common.presentation.screens.BaseViewModel
import io.paritytech.polkadotapp.common.utils.launchUnit
import io.paritytech.polkadotapp.design.components.avatar.AvatarUiModel
import io.paritytech.polkadotapp.design.configs.colors.AvatarColorScheme
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.GroupsInteractor
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.SayLoGroup
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.hex
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.toAccountId
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableSet
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import javax.inject.Inject

@Immutable
data class GroupMemberUiModel(
    val id: String,
    val name: String,
    val avatar: AvatarUiModel,
    val role: Role,
) {
    enum class Role { ME, OWNER, WAITING, UNREACHABLE, MEMBER }
}

@Immutable
data class GroupMembersUiState(
    val name: String,
    val description: String?,
    val members: ImmutableList<GroupMemberUiModel>,
    val candidates: ImmutableList<ContactPickUiModel>,
    val selected: ImmutableSet<AccountId>,
    val canManage: Boolean,
    val isChanging: Boolean,
    val hasFailed: Boolean,
    val inviteLink: String?,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class GroupMembersViewModel @Inject constructor(
    private val interactor: GroupsInteractor,
    private val sharingManager: SharingManager,
) : BaseViewModel() {
    private class Change(val isRunning: Boolean, val hasFailed: Boolean)

    private val groupId = MutableStateFlow<String?>(null)
    private val selected = MutableStateFlow<Set<AccountId>>(emptySet())
    private val change = MutableStateFlow(Change(isRunning = false, hasFailed = false))

    private val group = groupId.filterNotNull().flatMapLatest(interactor::observeGroup).filterNotNull()

    private val members = group.mapLatest { group ->
        val me = interactor.myId()
        group.members.map { member -> group.toMemberUi(member, me) }.sortedWith(compareBy({ it.role }, { it.name.lowercase() }))
    }

    private val candidates = combine(group, interactor.observeContacts(), interactor.observeSayLoPeers()) { group, contacts, sayLoPeers ->
        contacts.filter { it.accountId.hex() !in group.members }.map { contact ->
            val name = interactor.nameOf(contact.accountId.hex())
            ContactPickUiModel(
                accountId = contact.accountId,
                name = name,
                avatar = (interactor.photoOf(contact.accountId.hex()) ?: contact.avatarUrl)?.let { AvatarUiModel.Image(it) } ?: nameAvatar(name, contact.accountId),
                usesSayLo = contact.accountId.hex() in sayLoPeers,
            )
        }.sortedForPicking()
    }

    private val inviteLink = groupId.filterNotNull().flatMapLatest(interactor::observeInviteLink)

    val state: StateFlow<GroupMembersUiState?> = combine(
        group,
        members,
        candidates,
        selected,
        combineToPair(change, inviteLink),
    ) { group, members, candidates, selected, (change, inviteLink) ->
        GroupMembersUiState(
            name = group.name,
            description = group.description,
            members = members.toImmutableList(),
            candidates = candidates.toImmutableList(),
            selected = selected.toImmutableSet(),
            canManage = !group.left && group.owner == interactor.myId(),
            isChanging = change.isRunning,
            hasFailed = change.hasFailed,
            inviteLink = inviteLink,
        )
    }.stateIn(scope = this, started = SharingStarted.Eagerly, initialValue = null)

    fun onOpen(groupId: String) {
        this.groupId.value = groupId
        selected.value = emptySet()
        change.value = Change(isRunning = false, hasFailed = false)
    }

    fun onToggleContact(accountId: AccountId) {
        selected.update { if (accountId in it) it - accountId else it + accountId }
    }

    fun onAddSelected(onDone: () -> Unit) = changeGroup(added = selected.value.map { it.hex() }.toSet()) {
        selected.value = emptySet()
        onDone()
    }

    fun onRemove(member: GroupMemberUiModel) = changeGroup(removed = setOf(member.id)) {}

    fun onRename(name: String) = changeGroup(name = name) {}

    fun onDescription(description: String) = launchUnit {
        val groupId = groupId.value ?: return@launchUnit
        if (change.value.isRunning) return@launchUnit

        change.value = Change(isRunning = true, hasFailed = false)
        val result = interactor.setGroupDescription(groupId, description)
        change.value = Change(isRunning = false, hasFailed = result.isFailure)
    }

    fun onDissolve(onDone: () -> Unit) = launchUnit {
        val groupId = groupId.value ?: return@launchUnit
        interactor.dissolveGroup(groupId)
            .onSuccess { onDone() }
            .onFailure { change.value = Change(isRunning = false, hasFailed = true) }
    }

    fun onCreateLink() = launchUnit {
        val groupId = groupId.value ?: return@launchUnit
        interactor.createInviteLink(groupId)
            .onFailure { change.value = Change(isRunning = false, hasFailed = true) }
    }

    fun onTurnOffLink() {
        groupId.value?.let(interactor::turnOffInviteLink)
    }

    fun onShareLink(link: String) = sharingManager.shareText(link)

    fun onLeave(onDone: () -> Unit) = launchUnit {
        val groupId = groupId.value ?: return@launchUnit
        interactor.leaveGroup(groupId)
            .onSuccess { onDone() }
            .onFailure { change.value = Change(isRunning = false, hasFailed = true) }
    }

    private fun changeGroup(
        name: String = state.value?.name.orEmpty(),
        added: Set<String> = emptySet(),
        removed: Set<String> = emptySet(),
        onDone: () -> Unit,
    ) = launchUnit {
        val groupId = groupId.value ?: return@launchUnit
        if (change.value.isRunning) return@launchUnit

        change.value = Change(isRunning = true, hasFailed = false)
        val result = interactor.changeGroup(groupId, name, added, removed)
        change.value = Change(isRunning = false, hasFailed = result.isFailure)
        if (result.isSuccess) onDone()
    }

    private suspend fun SayLoGroup.toMemberUi(member: String, me: String): GroupMemberUiModel {
        val name = interactor.nameOf(member)
        return GroupMemberUiModel(
            id = member,
            name = name,
            avatar = interactor.photoOf(member)?.let { AvatarUiModel.Image(it) } ?: nameAvatar(name, member.toAccountId()),
            role = when {
                member == me -> GroupMemberUiModel.Role.ME
                member == owner -> GroupMemberUiModel.Role.OWNER
                member in pending -> GroupMemberUiModel.Role.WAITING
                member in unrouted -> GroupMemberUiModel.Role.UNREACHABLE
                else -> GroupMemberUiModel.Role.MEMBER
            },
        )
    }

    private fun nameAvatar(name: String, accountId: AccountId) = AvatarUiModel.Name(name, AvatarColorScheme.from(accountId.value))
}
