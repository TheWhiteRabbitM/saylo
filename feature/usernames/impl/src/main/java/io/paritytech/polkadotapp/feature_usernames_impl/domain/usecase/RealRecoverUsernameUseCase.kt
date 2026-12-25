package io.paritytech.polkadotapp.feature_usernames_impl.domain.usecase

import timber.log.Timber
import android.content.Context
import android.content.Intent
import dagger.hilt.android.qualifiers.ApplicationContext
import io.paritytech.polkadotapp.common.domain.model.toSubstrateAddress
import io.paritytech.polkadotapp.chains.multiNetwork.ChainRegistry
import io.paritytech.polkadotapp.chains.multiNetwork.KnownChains
import io.paritytech.polkadotapp.feature_account_api.data.repository.AccountRepository
import io.paritytech.polkadotapp.feature_account_api.data.repository.getWalletAccountIdIn
import io.paritytech.polkadotapp.feature_dotns_gateway_api.data.repository.DotNsGatewayRepository
import io.paritytech.polkadotapp.feature_dotns_gateway_api.domain.model.DotNsAccountNames
import io.paritytech.polkadotapp.feature_usernames_api.data.LocalUsernameStorage
import io.paritytech.polkadotapp.feature_usernames_api.domain.model.liteUsername
import io.paritytech.polkadotapp.feature_usernames_api.domain.usecase.RecoverUsernameUseCase
import javax.inject.Inject

class RealRecoverUsernameUseCase @Inject constructor(
    private val knownChains: KnownChains,
    private val chainRegistry: ChainRegistry,
    private val localUsernameStorage: LocalUsernameStorage,
    private val dotNsGatewayRepository: DotNsGatewayRepository,
    private val accountRepository: AccountRepository,
    @ApplicationContext private val context: Context
) : RecoverUsernameUseCase {
    override suspend fun invoke(): Result<Boolean> {
        var address = "?"
        return runCatching {
            val chain = chainRegistry.getChain(knownChains.assetHub)
            val accountId = accountRepository.getWalletAccountIdIn(chain)
            address = accountId.toSubstrateAddress(0)
            accountId
        }.fold(
            onSuccess = { accountId ->
                dotNsGatewayRepository.getAccountName(accountId)
                    .onSuccess { names ->
                        if (names?.liteUsername() == null) report(address, "nessun username trovato per questo account (risposta: $names)")
                    }
                    .onFailure { report(address, "lettura registro fallita:\n" + it.stackTraceToString()) }
                    .map { names -> saveLiteUsername(names) }
            },
            onFailure = {
                report(address, "impossibile derivare l'account:\n" + it.stackTraceToString())
                Result.failure(it)
            }
        )
    }

    private fun report(address: String, text: String) {
        Timber.w("Username recovery for $address: $text")
    }

    private suspend fun saveLiteUsername(names: DotNsAccountNames?): Boolean {
        val lite = names?.liteUsername() ?: return false
        localUsernameStorage.saveValue(lite)
        return true
    }
}
