package io.paritytech.polkadotapp.feature_settings_impl.presentation.connectedApps

import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.paritytech.polkadotapp.common.domain.privacy.SayLoPrivacy
import io.paritytech.polkadotapp.common.domain.privacy.SayLoSessionMode
import io.paritytech.polkadotapp.common.presentation.screens.BaseViewModel
import io.paritytech.polkadotapp.feature_app_connect_api.domain.ConnectedApp
import io.paritytech.polkadotapp.feature_app_connect_api.domain.ConnectedAppsRepository
import io.paritytech.polkadotapp.feature_chats_api.domain.profile.SayLoPhotoRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class ConnectedAppsViewModel @Inject constructor(
    private val connectedApps: ConnectedAppsRepository,
    private val photos: SayLoPhotoRepository,
    privacy: SayLoPrivacy,
) : BaseViewModel() {
    /** Empty under the panic PIN: a connected app would show that there is an account. */
    val apps: StateFlow<List<ConnectedApp>> = combine(connectedApps.observe(), privacy.mode) { apps, mode ->
        if (mode == SayLoSessionMode.NORMAL || mode == SayLoSessionMode.REVEALED) apps else emptyList()
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun disconnect(app: ConnectedApp) {
        connectedApps.disconnect(app.packageName)
        photos.onAppDisconnected(app.packageName)
    }
}
