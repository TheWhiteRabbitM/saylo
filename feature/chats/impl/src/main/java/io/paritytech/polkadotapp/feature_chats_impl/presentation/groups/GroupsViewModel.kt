package io.paritytech.polkadotapp.feature_chats_impl.presentation.groups

import io.paritytech.polkadotapp.common.presentation.ui.errors.UnexpectedPresentationError
import io.paritytech.polkadotapp.common.utils.logFailure
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.hex
import androidx.compose.runtime.Immutable
import dagger.hilt.android.lifecycle.HiltViewModel
import io.paritytech.polkadotapp.common.domain.model.AccountId
import io.paritytech.polkadotapp.common.presentation.screens.BaseViewModel
import io.paritytech.polkadotapp.common.utils.launchUnit
import io.paritytech.polkadotapp.design.components.avatar.AvatarUiModel
import io.paritytech.polkadotapp.design.configs.colors.AvatarColorScheme
import io.paritytech.polkadotapp.feature_chats_api.domain.username.FallbackUsernameGenerator
import io.paritytech.polkadotapp.feature_chats_api.presentation.model.ChatFeedPayload
import io.paritytech.polkadotapp.feature_chats_impl.ChatsRouter
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.GroupsInteractor
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.SayLoGroupsExtension
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableSet
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import javax.inject.Inject

@Immutable
data class GroupItemUiModel(
    val groupId: String,
    val name: String,
    val memberCount: Int,
    val readyCount: Int,
    val avatar: AvatarUiModel,
)

@Immutable
data class ContactPickUiModel(
    val accountId: AccountId,
    val name: String,
    val avatar: AvatarUiModel,
    val usesSayLo: Boolean,
)

/** Those who can join come first. */
internal fun List<ContactPickUiModel>.sortedForPicking(): List<ContactPickUiModel> =
    sortedWith(compareBy({ !it.usesSayLo }, { it.name.lowercase() }))

@Immutable
data class GroupsUiState(
    val groups: ImmutableList<GroupItemUiModel>,
    val contacts: ImmutableList<ContactPickUiModel>,
    val selected: ImmutableSet<AccountId>,
    val creating: Boolean,
    val error: Boolean,
)

@HiltViewModel
class GroupsViewModel @Inject constructor(
    private val interactor: GroupsInteractor,
    private val router: ChatsRouter,
    private val fallbackUsernameGenerator: FallbackUsernameGenerator,
) : BaseViewModel() {
    private val selected = MutableStateFlow<Set<AccountId>>(emptySet())
    private val creating = MutableStateFlow(false)
    private val error = MutableStateFlow(false)

    private val contacts = combine(interactor.observeContacts(), interactor.observeSayLoPeers()) { contacts, sayLoPeers ->
        contacts.map { contact ->
            val name = contact.username ?: fallbackUsernameGenerator.generateFromAccountId(contact.accountId)
            ContactPickUiModel(
                accountId = contact.accountId,
                name = name,
                avatar = (interactor.photoOf(contact.accountId.hex()) ?: contact.avatarUrl)?.let { AvatarUiModel.Image(it) }
                    ?: AvatarUiModel.Name(name, AvatarColorScheme.from(contact.accountId.value)),
                usesSayLo = contact.accountId.hex() in sayLoPeers,
            )
        }.sortedForPicking()
    }

    private val groups = interactor.observeGroups().map { groups ->
        groups.map { group ->
            GroupItemUiModel(
                groupId = group.groupId,
                name = group.name,
                memberCount = group.members.size,
                readyCount = group.ready.size,
                avatar = AvatarUiModel.Name(group.name.ifBlank { "#" }, AvatarColorScheme.from(group.groupId.encodeToByteArray())),
            )
        }
    }

    val state: StateFlow<GroupsUiState> = combine(groups, contacts, selected, creating, error) { groups, contacts, selected, creating, error ->
        GroupsUiState(
            groups = groups.toImmutableList(),
            contacts = contacts.toImmutableList(),
            selected = selected.toImmutableSet(),
            creating = creating,
            error = error,
        )
    }.stateIn(
        scope = this,
        started = SharingStarted.Eagerly,
        initialValue = GroupsUiState(persistentListOf(), persistentListOf(), persistentSetOf(), creating = false, error = false),
    )

    fun onToggleContact(accountId: AccountId) {
        selected.update { if (accountId in it) it - accountId else it + accountId }
    }

    fun onResetSelection() {
        selected.value = emptySet()
        error.value = false
    }

    fun onCreateGroup(name: String, onDone: () -> Unit) = launchUnit {
        if (creating.value || name.isBlank() || selected.value.isEmpty()) return@launchUnit
        creating.value = true
        error.value = false
        interactor.createGroup(name, selected.value.toList())
            .onSuccess { chatId ->
                selected.value = emptySet()
                onDone()
                router.openChatFeed(ChatFeedPayload.existingChat(chatId))
            }
            .onFailure { error.value = true }
        creating.value = false
    }

    fun onGroupClick(group: GroupItemUiModel) {
        router.openChatFeed(ChatFeedPayload.existingChat(SayLoGroupsExtension.chatIdFor(group.groupId)))
    }

    fun onLeaveGroup(group: GroupItemUiModel) = launchUnit {
        interactor.leaveGroup(group.groupId)
            .logFailure("Group not left")
            .onFailure { showPresentationError(UnexpectedPresentationError(it)) }
    }
}
