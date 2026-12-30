package io.paritytech.polkadotapp.feature_app_connect_impl.domain

import io.paritytech.polkadotapp.common.domain.model.AccountId
import io.paritytech.polkadotapp.common.domain.privacy.SayLoPrivacy
import io.paritytech.polkadotapp.common.domain.privacy.SayLoSessionMode
import io.paritytech.polkadotapp.feature_account_api.data.repository.AccountRepository
import io.paritytech.polkadotapp.feature_app_connect_api.domain.AppPermission
import io.paritytech.polkadotapp.feature_app_connect_api.domain.ConnectedApp
import io.paritytech.polkadotapp.feature_app_connect_api.domain.ConnectedAppsRepository
import io.paritytech.polkadotapp.feature_usernames_api.domain.usecase.UsernameOfAccountUseCase
import javax.inject.Inject

data class SharedIdentity(
    val username: String,
    val accountId: AccountId,
)

sealed interface ConnectRequest {
    data class Ready(
        val caller: AppCaller,
        val identity: SharedIdentity,
        val permissions: Set<AppPermission>,
    ) : ConnectRequest

    data object UnknownCaller : ConnectRequest

    data object NoAccount : ConnectRequest
}

class AppConnectInteractor @Inject constructor(
    private val callerResolver: AppCallerResolver,
    private val connectedApps: ConnectedAppsRepository,
    private val accountRepository: AccountRepository,
    private val usernameOfAccount: UsernameOfAccountUseCase,
    private val privacy: SayLoPrivacy,
) {
    /** What to show for a request from [callingPackage], which must come from Android and never from the request itself. */
    suspend fun prepare(callingPackage: String?, permissions: Set<AppPermission>): ConnectRequest {
        val caller = callingPackage?.let(callerResolver::resolve) ?: return ConnectRequest.UnknownCaller
        val identity = identity() ?: return ConnectRequest.NoAccount
        return ConnectRequest.Ready(caller, identity, permissions)
    }

    /** Checks again first: the app could have been replaced, or SayLo locked, while the question was on screen. */
    suspend fun approve(shown: ConnectRequest.Ready): SharedIdentity? {
        if (prepare(shown.caller.packageName, shown.permissions) != shown) return null

        connectedApps.connect(ConnectedApp(shown.caller.packageName, shown.caller.certificate, shown.caller.label, shown.permissions))
        return shown.identity
    }

    /** Null when [callingPackage] is not connected. */
    fun permissions(callingPackage: String?): Set<AppPermission>? = connectedApp(callingPackage)?.permissions

    fun connectedApp(callingPackage: String?): ConnectedApp? {
        val caller = callingPackage?.let(callerResolver::resolve) ?: return null
        return connectedApps.find(caller.packageName, caller.certificate)
    }

    // Under the panic PIN SayLo looks freshly installed, so other apps get the same answer as from an empty one.
    private suspend fun identity(): SharedIdentity? {
        val unlocked = privacy.mode.value == SayLoSessionMode.NORMAL || privacy.mode.value == SayLoSessionMode.REVEALED
        if (!unlocked || !accountRepository.areAccountsInitialized()) return null

        val username = usernameOfAccount.getUsername().getOrNull()?.username ?: return null
        return SharedIdentity(username.getDisplayUsername(), accountRepository.getWalletAccount().defaultAccountId())
    }
}
