package io.paritytech.polkadotapp.feature_chats_api.domain.profile

import android.net.Uri
import kotlinx.coroutines.flow.Flow

const val SAYLO_PHOTO_MAX_BYTES = 2_000

/**
 * @property photo null when there is none.
 * @property isFromApp the photo follows the one of a connected app.
 * @property offeredBy the connected app that has a photo to use, or null.
 */
class MyProfilePhoto(val photo: ByteArray?, val isFromApp: Boolean, val offeredBy: String?) {
    companion object {
        val NONE = MyProfilePhoto(photo = null, isFromApp = false, offeredBy = null)
    }
}

/** The photo a SayLo user shows to their contacts. Contacts who use SayLo receive it after the next message sent to them. */
interface SayLoPhotoRepository {
    fun observeMyPhoto(): Flow<MyProfilePhoto>

    /** Shrinks the image to a square of at most [SAYLO_PHOTO_MAX_BYTES], without its metadata. */
    suspend fun shrink(image: Uri): Result<ByteArray>

    fun setMyPhoto(photo: ByteArray?)

    /** Uses the photo of the connected app from now on, and changes with it. */
    fun useAppPhoto()

    /** [photo] is empty when the user has none in that app. Nothing is used until the user asks for it. */
    fun onAppPhoto(packageName: String, label: String, photo: ByteArray)

    /** A photo that came from the app stays, but no longer follows it. */
    fun onAppDisconnected(packageName: String)
}
