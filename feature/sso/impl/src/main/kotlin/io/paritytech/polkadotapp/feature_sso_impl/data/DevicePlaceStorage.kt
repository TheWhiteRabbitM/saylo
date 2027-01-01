package io.paritytech.polkadotapp.feature_sso_impl.data

import io.paritytech.polkadotapp.common.data.storage.preferences.Preferences
import javax.inject.Inject

/** Which device took each place last. A place stays with a device after it is unlinked, until another one needs it. */
class DevicePlaceStorage @Inject constructor(
    private val preferences: Preferences,
) {
    class Occupant(val sessionId: String, val since: Long)

    fun occupantOf(place: Int): Occupant? {
        val (since, sessionId) = preferences.getString(key(place))?.split(SEPARATOR, limit = 2)?.takeIf { it.size == 2 } ?: return null

        return since.toLongOrNull()?.let { Occupant(sessionId, it) }
    }

    fun assign(place: Int, occupant: Occupant) {
        preferences.putString(key(place), "${occupant.since}$SEPARATOR${occupant.sessionId}")
    }

    private fun key(place: Int) = "linked_device_place_$place"

    private companion object {
        const val SEPARATOR = ":"
    }
}
