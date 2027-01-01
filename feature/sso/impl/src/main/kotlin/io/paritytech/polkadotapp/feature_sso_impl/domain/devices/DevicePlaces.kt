package io.paritytech.polkadotapp.feature_sso_impl.domain.devices

import io.paritytech.polkadotapp.common.utils.blake2b256
import io.paritytech.polkadotapp.feature_account_api.domain.usecase.SharedSecretDerivationUseCase
import io.paritytech.polkadotapp.feature_sso_impl.data.DevicePlaceStorage
import io.paritytech.polkadotapp.feature_sso_impl.data.encryption.SsoDerivationDomains
import io.paritytech.polkadotapp.feature_statement_store_api.data.StatementChannel
import io.paritytech.polkadotapp.feature_statement_store_api.domain.DeviceStatementChannels
import io.paritytech.polkadotapp.feature_statement_store_api.domain.OutgoingChannels
import timber.log.Timber
import javax.inject.Inject

// Each device holds up to four statements of the fifteen an account has room for.
private const val PLACES = 2

/**
 * Two places for linked devices. The one left free longest goes first, so that an unlinked device that is off can
 * still read that it was unlinked. Further devices, and those linked before places existed, use channels of their own.
 */
class DevicePlaces @Inject constructor(
    private val storage: DevicePlaceStorage,
    private val secretDerivation: SharedSecretDerivationUseCase,
) : DeviceStatementChannels {
    fun assign(sessionId: String, linkedSessionIds: Set<String>) {
        if (placeOf(sessionId) != null) return

        val place = (0 until PLACES)
            .filter { storage.occupantOf(it)?.sessionId !in linkedSessionIds }
            .minByOrNull { storage.occupantOf(it)?.since ?: 0L }

        if (place == null) Timber.i("devicePlaces: all taken") else storage.assign(place, DevicePlaceStorage.Occupant(sessionId, System.currentTimeMillis()))
    }

    override suspend fun channelsFor(deviceSessionId: String, session: DeviceStatementChannels.Session): OutgoingChannels? {
        val place = placeOf(deviceSessionId) ?: return null

        return OutgoingChannels(
            request = secretChannel("$place:${session.name}:request"),
            response = secretChannel("$place:${session.name}:response"),
        )
    }

    /** Only the device that is being linked needs an answer, so all answers share one channel. */
    suspend fun answerChannel(): StatementChannel = secretChannel("answer")

    private fun placeOf(sessionId: String): Int? = (0 until PLACES).find { storage.occupantOf(it)?.sessionId == sessionId }

    // Derived from a secret, so that nobody can tell from the network how many devices an account has linked.
    private suspend fun secretChannel(name: String): StatementChannel {
        val secret = secretDerivation.deriveForDomain(SsoDerivationDomains.SSO_DERIVATION_DOMAIN).privateKey.bytes.value

        return "saylo:device:$name".encodeToByteArray().blake2b256(secret.blake2b256())
    }
}
