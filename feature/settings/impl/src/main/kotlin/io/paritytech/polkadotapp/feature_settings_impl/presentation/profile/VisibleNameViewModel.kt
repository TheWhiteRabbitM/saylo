package io.paritytech.polkadotapp.feature_settings_impl.presentation.profile

import dagger.hilt.android.lifecycle.HiltViewModel
import io.paritytech.polkadotapp.common.domain.privacy.SayLoPrivacy
import io.paritytech.polkadotapp.common.domain.privacy.SayLoSessionMode
import io.paritytech.polkadotapp.common.presentation.screens.BaseViewModel
import io.paritytech.polkadotapp.common.utils.launchUnit
import io.paritytech.polkadotapp.feature_chats_api.domain.profile.SayLoProfileRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class VisibleNameViewModel @Inject constructor(
    private val profileRepository: SayLoProfileRepository,
    private val privacy: SayLoPrivacy,
) : BaseViewModel() {
    // Under the panic PIN the real name must neither show nor be replaced.
    private val decoyNickname = MutableStateFlow<String?>(null)

    val nickname: StateFlow<String?> = combine(profileRepository.observeMyNickname(), decoyNickname, privacy.mode) { real, decoy, mode ->
        if (mode == SayLoSessionMode.DECOY) decoy else real
    }.stateIn(this, SharingStarted.Eagerly, null)

    fun onSave(value: String) = launchUnit {
        if (privacy.mode.value == SayLoSessionMode.DECOY) {
            decoyNickname.value = value.trim().ifEmpty { null }
        } else {
            profileRepository.setMyNickname(value)
        }
    }
}
