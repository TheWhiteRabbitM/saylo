package io.paritytech.polkadotapp.feature_app_connect_impl.domain

import io.paritytech.polkadotapp.common.domain.privacy.SayLoPrivacy
import io.paritytech.polkadotapp.common.domain.privacy.SayLoSessionMode
import io.paritytech.polkadotapp.feature_account_api.data.repository.AccountRepository
import io.paritytech.polkadotapp.feature_app_connect_api.domain.AppPermission
import javax.inject.Inject

class AppRequestGate @Inject constructor(
    private val appConnect: AppConnectInteractor,
    private val accountRepository: AccountRepository,
    private val privacy: SayLoPrivacy,
) {
    /** Null if the request may go on. [callingPackage] must come from Android, never from the request itself. */
    suspend fun refusal(callingPackage: String?, permission: AppPermission, isValid: Boolean): FeedResult? = when {
        permission !in appConnect.permissions(callingPackage).orEmpty() -> FeedResult.NOT_ALLOWED
        !isValid -> FeedResult.INVALID
        // The panic PIN must not show that there is an account, so it looks like a network problem.
        privacy.mode.value == SayLoSessionMode.DECOY -> FeedResult.OFFLINE
        !privacy.isOpenForOtherApps() -> FeedResult.LOCKED
        !accountRepository.areAccountsInitialized() -> FeedResult.NOT_ALLOWED
        else -> null
    }
}
