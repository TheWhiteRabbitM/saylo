package io.paritytech.polkadotapp.feature_chats_impl.presentation.groups

import androidx.compose.runtime.Immutable
import dagger.hilt.android.lifecycle.HiltViewModel
import io.paritytech.polkadotapp.common.presentation.screens.BaseViewModel
import io.paritytech.polkadotapp.common.utils.launchUnit
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.GroupsInteractor
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.SayLoGroupEnvelope
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import javax.inject.Inject

@Immutable
data class GroupInviteUiModel(
    val groupId: String,
    val inviter: String,
    val inviterName: String,
    val groupName: String,
    val status: AnswerStatus,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class GroupInvitesViewModel @Inject constructor(
    private val interactor: GroupsInteractor,
) : BaseViewModel() {
    private class NamedInvite(val groupId: String, val inviter: String, val inviterName: String, val groupName: String)

    private val statuses = MutableStateFlow<Map<String, AnswerStatus>>(emptyMap())

    private val named = interactor.observeGroupInvites().mapLatest { invites ->
        invites.mapNotNull { invite ->
            SayLoGroupEnvelope.parsePayload(invite.payload)?.let {
                NamedInvite(invite.groupId, invite.inviter, interactor.nameOf(invite.inviter), it.name)
            }
        }
    }

    val invites: StateFlow<ImmutableList<GroupInviteUiModel>> = combine(named, statuses) { named, statuses ->
        named.map {
            GroupInviteUiModel(it.groupId, it.inviter, it.inviterName, it.groupName, statuses[it.groupId] ?: AnswerStatus.WAITING)
        }.toImmutableList()
    }.stateIn(scope = this, started = SharingStarted.Eagerly, initialValue = persistentListOf())

    fun onAccept(groupId: String) = answer(groupId) { interactor.acceptGroupInvite(groupId) }

    fun onDecline(groupId: String) = answer(groupId) { interactor.refuseGroupInvite(groupId) }

    private fun answer(groupId: String, send: suspend () -> Result<Unit>) = launchUnit {
        if (statuses.value[groupId] == AnswerStatus.ACCEPTING) return@launchUnit

        statuses.update { it + (groupId to AnswerStatus.ACCEPTING) }
        send()
            .onSuccess { statuses.update { it - groupId } }
            .onFailure { statuses.update { it + (groupId to AnswerStatus.FAILED) } }
    }
}
