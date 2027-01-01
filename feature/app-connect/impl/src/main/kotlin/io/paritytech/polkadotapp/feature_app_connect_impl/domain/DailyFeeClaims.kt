@file:OptIn(ExperimentalTime::class)

package io.paritytech.polkadotapp.feature_app_connect_impl.domain

import io.paritytech.polkadotapp.common.data.storage.preferences.Preferences
import io.paritytech.polkadotapp.common.domain.model.CurrentTimeContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.days
import kotlin.time.ExperimentalTime

/** A person has 50 claims a day for everything. This keeps one app from using them up, also if it is connected again. */
@Singleton
class DailyFeeClaims @Inject constructor(
    private val preferences: Preferences,
    private val currentTimeContext: CurrentTimeContext,
) {
    fun hasLeft(packageName: String): Boolean = (today().claims[packageName] ?: 0) < MAX_PER_APP

    @Synchronized
    fun count(packageName: String) {
        val today = today()
        val claims = today.claims + (packageName to (today.claims[packageName] ?: 0) + 1)
        preferences.putString(KEY, Json.encodeToString(Stored(today.day, claims)))
    }

    private fun today(): Stored {
        val day = currentTimeContext.currentTime().epochSeconds / 1.days.inWholeSeconds
        return read()?.takeIf { it.day == day } ?: Stored(day, emptyMap())
    }

    private fun read(): Stored? = preferences.getString(KEY)?.let { value ->
        runCatching { Json.decodeFromString<Stored>(value) }
            .onFailure { Timber.e(it, "Fee claims could not be read") }
            .getOrNull()
    }

    /** [day] counts as on chain, in UTC. */
    @Serializable
    private class Stored(val day: Long, val claims: Map<String, Int>)

    companion object {
        const val MAX_PER_APP = 5
        private const val KEY = "saylo_network_fee_claims"
    }
}
