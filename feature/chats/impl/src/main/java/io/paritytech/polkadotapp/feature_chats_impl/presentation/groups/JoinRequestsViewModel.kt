package io.paritytech.polkadotapp.feature_chats_impl.presentation.groups

import androidx.compose.runtime.Immutable
import dagger.hilt.android.lifecycle.HiltViewModel
import io.paritytech.polkadotapp.common.presentation.screens.BaseViewModel
import io.paritytech.polkadotapp.common.utils.launchUnit
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.GroupsInteractor
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.invite.SayLoJoinRequest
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
data class JoinRequestUiModel(
    val request: SayLoJoinRequest,
    val memberName: String,
    val groupName: String,
    val status: Status,
) {
    enum class Status { WAITING, ACCEPTING, FAILED }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class JoinRequestsViewModel @Inject constructor(
    private val interactor: GroupsInteractor,
) : BaseViewModel() {
    private class NamedRequest(val request: SayLoJoinRequest, val memberName: String, val groupName: String)

    private val statuses = MutableStateFlow<Map<SayLoJoinRequest, JoinRequestUiModel.Status>>(emptyMap())

    private val named = interactor.observeJoinRequests().mapLatest { requests ->
        requests.map { (request, group) -> NamedRequest(request, interactor.nameOf(request.member), group.name) }
    }

    val requests: StateFlow<ImmutableList<JoinRequestUiModel>> = combine(named, statuses) { named, statuses ->
        named.map {
            JoinRequestUiModel(it.request, it.memberName, it.groupName, statuses[it.request] ?: JoinRequestUiModel.Status.WAITING)
        }.toImmutableList()
    }.stateIn(scope = this, started = SharingStarted.Eagerly, initialValue = persistentListOf())

    fun onAccept(request: SayLoJoinRequest) = launchUnit {
        if (statuses.value[request] == JoinRequestUiModel.Status.ACCEPTING) return@launchUnit

        statuses.update { it + (request to JoinRequestUiModel.Status.ACCEPTING) }
        interactor.acceptJoinRequest(request)
            .onSuccess { statuses.update { it - request } }
            .onFailure { statuses.update { it + (request to JoinRequestUiModel.Status.FAILED) } }
    }

    fun onDecline(request: SayLoJoinRequest) {
        interactor.declineJoinRequest(request)
        statuses.update { it - request }
    }
}
