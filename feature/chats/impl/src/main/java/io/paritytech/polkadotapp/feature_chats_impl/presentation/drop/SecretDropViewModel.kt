package io.paritytech.polkadotapp.feature_chats_impl.presentation.drop

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.paritytech.polkadotapp.common.R as RCommon
import io.paritytech.polkadotapp.common.domain.privacy.SayLoDropEntry
import io.paritytech.polkadotapp.common.domain.privacy.SayLoDropPage
import io.paritytech.polkadotapp.feature_chats_impl.domain.drop.SecretDropCodec
import io.paritytech.polkadotapp.feature_chats_impl.domain.drop.SecretDropInteractor
import io.paritytech.polkadotapp.feature_statement_store_api.domain.slotAllocator.StatementStoreSlotAllocationError
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SecretDropUiState(
    val working: Boolean = false,
    /** Set once a message was left: the words to pass on. */
    val phrase: String? = null,
    /** Set once a message was picked up. Kept in memory only. */
    val pickedUpText: String? = null,
    @StringRes val error: Int? = null,
)

@HiltViewModel
class SecretDropViewModel @Inject constructor(
    private val interactor: SecretDropInteractor,
    private val entry: SayLoDropEntry,
) : ViewModel() {
    val page: StateFlow<SayLoDropPage?> = entry.page

    private val _state = MutableStateFlow(SecretDropUiState())
    val state: StateFlow<SecretDropUiState> = _state.asStateFlow()

    private var pickUpJob: Job? = null

    fun onLeaveClick(text: String) {
        if (_state.value.working || text.isBlank()) return
        _state.value = SecretDropUiState(working = true)

        viewModelScope.launch {
            _state.value = interactor.leave(text.trim()).fold(
                onSuccess = { SecretDropUiState(phrase = it) },
                onFailure = { SecretDropUiState(error = it.leaveErrorText()) },
            )
        }
    }

    fun onPickUpClick(input: String) {
        if (_state.value.working) return
        val phrase = SecretDropCodec.normalizePhrase(input)
        if (phrase == null) {
            _state.value = SecretDropUiState(error = RCommon.string.drop_error_six_words)
            return
        }
        _state.value = SecretDropUiState(working = true)

        pickUpJob = viewModelScope.launch {
            _state.value = interactor.pickUp(phrase).fold(
                onSuccess = { message ->
                    if (message != null) {
                        SecretDropUiState(pickedUpText = message.text)
                    } else {
                        SecretDropUiState(error = RCommon.string.drop_error_not_found)
                    }
                },
                onFailure = { SecretDropUiState(error = RCommon.string.drop_error_network) },
            )
        }
    }

    fun onDismiss() {
        entry.close()
        // A message being left is still on its way and its phrase would be lost: reopening the page shows the outcome.
        val isLeaving = _state.value.working && pickUpJob?.isActive != true
        // Nor is the phrase dropped by leaving the page or by the app lock: only by [onDoneClick].
        if (isLeaving || _state.value.phrase != null) return
        clear()
    }

    fun onDoneClick() {
        entry.close()
        clear()
    }

    private fun clear() {
        pickUpJob?.cancel()
        _state.value = SecretDropUiState()
    }

    @StringRes
    private fun Throwable.leaveErrorText(): Int = when (this) {
        is StatementStoreSlotAllocationError.NoAllocationAvailable -> RCommon.string.drop_error_no_slots
        else -> RCommon.string.drop_error_leave_failed
    }
}
