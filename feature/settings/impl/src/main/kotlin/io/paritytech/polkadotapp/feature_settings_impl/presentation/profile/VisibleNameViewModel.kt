package io.paritytech.polkadotapp.feature_settings_impl.presentation.profile

import dagger.hilt.android.lifecycle.HiltViewModel
import io.paritytech.polkadotapp.common.presentation.screens.BaseViewModel
import io.paritytech.polkadotapp.common.utils.launchUnit
import io.paritytech.polkadotapp.feature_chats_api.domain.profile.SayLoProfileRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class VisibleNameViewModel @Inject constructor(
    private val profileRepository: SayLoProfileRepository,
) : BaseViewModel() {
    val nickname: StateFlow<String?> = profileRepository.observeMyNickname()
        .stateIn(this, SharingStarted.Eagerly, null)

    fun onSave(value: String) = launchUnit {
        profileRepository.setMyNickname(value)
    }
}
