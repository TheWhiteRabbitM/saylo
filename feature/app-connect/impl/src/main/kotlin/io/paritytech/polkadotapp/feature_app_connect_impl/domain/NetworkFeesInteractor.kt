package io.paritytech.polkadotapp.feature_app_connect_impl.domain

import io.paritytech.polkadotapp.common.domain.model.toDataByteArray
import io.paritytech.polkadotapp.feature_app_connect_api.domain.AppPermission
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.seconds

private const val ACCOUNT_BYTES = 32
private val FEES_TIMEOUT = 120.seconds

@Singleton
class NetworkFeesInteractor @Inject constructor(
    private val gate: AppRequestGate,
    private val sponsor: NetworkFeesSponsor,
) {
    private val lock = Mutex()

    /** [callingPackage] must come from Android, never from the request itself. */
    suspend fun ensureFunded(callingPackage: String?, account: ByteArray?): FeedResult =
        withTimeoutOrNull(FEES_TIMEOUT) {
            lock.withLock {
                gate.refusal(callingPackage, AppPermission.NETWORK_FEES, isValid = account?.size == ACCOUNT_BYTES)
                    ?: sponsor.ensureFunded(requireNotNull(callingPackage), requireNotNull(account).toDataByteArray())
            }
        } ?: FeedResult.OFFLINE
}
