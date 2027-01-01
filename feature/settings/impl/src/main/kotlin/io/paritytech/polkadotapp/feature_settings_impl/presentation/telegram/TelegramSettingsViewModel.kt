package io.paritytech.polkadotapp.feature_settings_impl.presentation.telegram

import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.paritytech.polkadotapp.common.domain.privacy.SayLoPrivacy
import io.paritytech.polkadotapp.common.domain.privacy.SayLoSessionMode
import io.paritytech.polkadotapp.common.presentation.screens.BaseViewModel
import io.paritytech.polkadotapp.common.utils.launchUnit
import io.paritytech.polkadotapp.feature_chats_api.domain.telegram.TelegramConnectError
import io.paritytech.polkadotapp.feature_chats_api.domain.telegram.TelegramConnection
import io.paritytech.polkadotapp.feature_chats_api.domain.telegram.TelegramConnectionState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import javax.inject.Inject

enum class TelegramSetupError { INVALID_TOKEN, NO_NETWORK }

data class TelegramSetupUiState(
    val isOpen: Boolean,
    val isWorking: Boolean,
    val error: TelegramSetupError?,
)

private val CLOSED = TelegramSetupUiState(isOpen = false, isWorking = false, error = null)

@HiltViewModel
class TelegramSettingsViewModel @Inject constructor(
    private val connection: TelegramConnection,
    privacy: SayLoPrivacy,
) : BaseViewModel() {
    /** Null under the panic PIN, where nothing may tell that there are other chats. */
    val connectionState: StateFlow<TelegramConnectionState?> = combine(connection.observeState(), privacy.mode) { state, mode ->
        state.takeIf { mode == SayLoSessionMode.NORMAL || mode == SayLoSessionMode.REVEALED }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val setup = MutableStateFlow(CLOSED)

    fun onOpen() = setup.update { it.copy(isOpen = true) }

    fun onClose() = setup.update { it.copy(isOpen = false, error = null) }

    fun onConnect(token: String) = launchUnit {
        if (setup.value.isWorking) return@launchUnit
        setup.update { it.copy(isWorking = true, error = null) }

        val error = connection.connect(token).exceptionOrNull()?.let {
            if (it is TelegramConnectError.InvalidToken) TelegramSetupError.INVALID_TOKEN else TelegramSetupError.NO_NETWORK
        }
        setup.update { it.copy(isWorking = false, error = error) }
    }

    fun onConfirmProfile() = launchUnit { connection.confirmProfile() }

    fun onRefuseProfile() = launchUnit { connection.refuseProfile() }

    fun onForgetIgnored() = launchUnit { connection.forgetIgnoredPeople() }

    fun onDisconnect(deleteChats: Boolean) = launchUnit {
        connection.disconnect(deleteChats)
        onClose()
    }
}
