package io.paritytech.polkadotapp.common.utils

import android.content.Context
import android.os.PowerManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.seconds

/** Something arrived while the phone may be asleep: gives the app a moment to handle it before it sleeps again. */
interface KeepAwake {
    fun forAMoment()
}

@Singleton
class RealKeepAwake @Inject constructor(@ApplicationContext context: Context) : KeepAwake {
    private val wakeLock = context.getSystemService(PowerManager::class.java)
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SayLo:incoming")
        .apply { setReferenceCounted(false) }

    override fun forAMoment() = wakeLock.acquire(MOMENT.inWholeMilliseconds)

    private companion object {
        val MOMENT = 5.seconds
    }
}
