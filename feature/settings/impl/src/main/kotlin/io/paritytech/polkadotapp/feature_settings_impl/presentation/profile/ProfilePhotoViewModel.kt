package io.paritytech.polkadotapp.feature_settings_impl.presentation.profile

import android.net.Uri
import dagger.hilt.android.lifecycle.HiltViewModel
import io.paritytech.polkadotapp.common.domain.privacy.SayLoPrivacy
import io.paritytech.polkadotapp.common.domain.privacy.SayLoSessionMode
import io.paritytech.polkadotapp.common.presentation.screens.BaseViewModel
import io.paritytech.polkadotapp.common.utils.launchUnit
import io.paritytech.polkadotapp.feature_chats_api.domain.profile.MyProfilePhoto
import io.paritytech.polkadotapp.feature_chats_api.domain.profile.SayLoPhotoRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import timber.log.Timber
import javax.inject.Inject

@HiltViewModel
class ProfilePhotoViewModel @Inject constructor(
    private val photos: SayLoPhotoRepository,
    privacy: SayLoPrivacy,
) : BaseViewModel() {
    val mode: StateFlow<SayLoSessionMode> = privacy.mode

    // Under the panic PIN the real photo must neither show nor be replaced.
    private val decoyPhoto = MutableStateFlow(MyProfilePhoto.NONE)

    val photo: StateFlow<MyProfilePhoto> = combine(photos.observeMyPhoto(), decoyPhoto, mode) { real, decoy, mode ->
        if (mode == SayLoSessionMode.DECOY) decoy else real
    }.stateIn(this, SharingStarted.Eagerly, MyProfilePhoto.NONE)

    val hasFailed = MutableStateFlow(false)

    // SayLo can lock while the picker is open. The photo then belongs to whoever opened it.
    private var isPickedInDecoy = false

    fun onPickerOpened() {
        hasFailed.value = false
        isPickedInDecoy = mode.value == SayLoSessionMode.DECOY
    }

    fun onPicked(image: Uri?) = launchUnit {
        if (image == null) return@launchUnit
        photos.shrink(image)
            .onSuccess { set(it, isDecoy = isPickedInDecoy) }
            .onFailure {
                Timber.w(it, "Profile photo not read")
                hasFailed.value = true
            }
    }

    fun onUseAppPhoto() = photos.useAppPhoto()

    fun onRemove() = set(null, isDecoy = mode.value == SayLoSessionMode.DECOY)

    private fun set(photo: ByteArray?, isDecoy: Boolean) {
        if (isDecoy) {
            decoyPhoto.value = MyProfilePhoto(photo, isFromApp = false, offeredBy = null)
        } else {
            photos.setMyPhoto(photo)
        }
    }
}
