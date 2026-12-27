package io.paritytech.polkadotapp.feature_chats_impl.presentation.update

import dagger.hilt.android.lifecycle.HiltViewModel
import io.paritytech.polkadotapp.common.presentation.screens.BaseViewModel
import io.paritytech.polkadotapp.feature_chats_impl.data.update.SayLoUpdateRepository
import io.paritytech.polkadotapp.feature_chats_impl.domain.update.SayLoUpdate
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class SayLoUpdateViewModel @Inject constructor(
    private val repository: SayLoUpdateRepository,
) : BaseViewModel() {
    val offer: StateFlow<SayLoUpdate?> = repository.observeOffer()
        .stateIn(scope = this, started = SharingStarted.Eagerly, initialValue = null)

    fun onLater(update: SayLoUpdate) = repository.dismiss(update)
}
