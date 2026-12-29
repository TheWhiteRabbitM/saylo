package io.paritytech.polkadotapp.feature_chats_impl.presentation.groups

import androidx.compose.runtime.Immutable
import dagger.hilt.android.lifecycle.HiltViewModel
import io.paritytech.polkadotapp.common.domain.privacy.SayLoPrivacy
import io.paritytech.polkadotapp.common.domain.privacy.SayLoSessionMode
import io.paritytech.polkadotapp.common.presentation.screens.BaseViewModel
import io.paritytech.polkadotapp.common.utils.launchUnit
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.SayLoGroupNames
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.invite.SayLoGroupJoiner
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.invite.SayLoGroupLink
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.invite.SayLoJoinInbox
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.invite.SayLoJoinOutcome
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.toAccountId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import javax.inject.Inject

@Immutable
data class GroupJoinUiState(
    val groupName: String,
    val ownerName: String,
    val step: Step,
) {
    sealed interface Step {
        data object Ready : Step
        data object Sending : Step
        data object Failed : Step
        data class Done(val outcome: SayLoJoinOutcome) : Step
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class GroupJoinViewModel @Inject constructor(
    private val inbox: SayLoJoinInbox,
    private val joiner: SayLoGroupJoiner,
    private val names: SayLoGroupNames,
    privacy: SayLoPrivacy,
) : BaseViewModel() {
    private class Opened(val link: SayLoGroupLink, val ownerName: String)

    private class Progress(val link: SayLoGroupLink, val step: GroupJoinUiState.Step)

    private val progress = MutableStateFlow<Progress?>(null)

    private val opened = inbox.link.transformLatest { link ->
        emitAll(
            if (link == null) {
                flowOf(null)
            } else {
                flow {
                    val owner = link.owner.toAccountId()
                    emit(Opened(link, names.cachedNameOf(owner)))
                    emit(Opened(link, names.nameOf(owner)))
                }
            }
        )
    }

    /** Null while the app is locked, or opened with the panic PIN. */
    val state: StateFlow<GroupJoinUiState?> = combine(opened, progress, privacy.mode) { opened, progress, mode ->
        val isOpen = mode == SayLoSessionMode.NORMAL || mode == SayLoSessionMode.REVEALED
        opened?.takeIf { isOpen }?.let {
            GroupJoinUiState(
                groupName = it.link.groupName,
                ownerName = it.ownerName,
                step = progress?.takeIf { progress -> progress.link == it.link }?.step ?: GroupJoinUiState.Step.Ready,
            )
        }
    }.stateIn(scope = this, started = SharingStarted.Eagerly, initialValue = null)

    fun onAsk() = launchUnit {
        val link = inbox.link.value ?: return@launchUnit
        if (state.value?.step == GroupJoinUiState.Step.Sending) return@launchUnit

        progress.value = Progress(link, GroupJoinUiState.Step.Sending)
        val step = joiner.join(link).fold(
            onSuccess = { GroupJoinUiState.Step.Done(it) },
            onFailure = { GroupJoinUiState.Step.Failed },
        )
        progress.value = Progress(link, step)
    }

    fun onClose() {
        inbox.close()
        progress.value = null
    }
}
