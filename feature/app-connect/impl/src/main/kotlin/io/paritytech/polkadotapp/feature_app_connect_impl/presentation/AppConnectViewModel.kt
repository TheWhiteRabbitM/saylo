package io.paritytech.polkadotapp.feature_app_connect_impl.presentation

import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.paritytech.polkadotapp.common.domain.privacy.SayLoPrivacy
import io.paritytech.polkadotapp.common.domain.privacy.SayLoSessionMode
import io.paritytech.polkadotapp.common.presentation.screens.BaseViewModel
import io.paritytech.polkadotapp.feature_app_connect_api.domain.AppPermission
import io.paritytech.polkadotapp.feature_app_connect_impl.domain.AppConnectInteractor
import io.paritytech.polkadotapp.feature_app_connect_impl.domain.ConnectRequest
import io.paritytech.polkadotapp.feature_app_connect_impl.domain.SharedIdentity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface AppConnectOutcome {
    data class Allowed(val identity: SharedIdentity, val permissions: Set<AppPermission>) : AppConnectOutcome

    data object Failed : AppConnectOutcome
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AppConnectViewModel @Inject constructor(
    private val interactor: AppConnectInteractor,
    privacy: SayLoPrivacy,
) : BaseViewModel() {
    private class Caller(val packageName: String?, val permissions: Set<AppPermission>)

    private val caller = MutableStateFlow<Caller?>(null)
    private val outcomeChannel = Channel<AppConnectOutcome>(Channel.CONFLATED)

    val outcome = outcomeChannel.receiveAsFlow()

    /** Null while SayLo is locked or still looking. */
    val request: StateFlow<ConnectRequest?> = combine(caller.filterNotNull(), privacy.mode, ::Pair)
        .mapLatest { (caller, mode) -> if (mode == SayLoSessionMode.LOCKED) null else interactor.prepare(caller.packageName, caller.permissions) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** [permissions] are the keys the app asks for. Those SayLo does not know are left out. */
    fun onCaller(packageName: String?, permissions: List<String>) {
        caller.value = Caller(packageName, AppPermission.fromKeys(permissions))
    }

    fun onAllowClick() {
        val shown = request.value as? ConnectRequest.Ready ?: return
        viewModelScope.launch {
            val identity = interactor.approve(shown)
            outcomeChannel.trySend(identity?.let { AppConnectOutcome.Allowed(it, shown.permissions) } ?: AppConnectOutcome.Failed)
        }
    }
}
