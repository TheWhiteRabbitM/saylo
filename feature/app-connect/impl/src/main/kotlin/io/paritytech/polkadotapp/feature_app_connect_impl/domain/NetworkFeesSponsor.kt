package io.paritytech.polkadotapp.feature_app_connect_impl.domain

import io.paritytech.polkadotapp.chains.multiNetwork.KnownChains
import io.paritytech.polkadotapp.chains.multiNetwork.connection.ChainConnectionRefCounter
import io.paritytech.polkadotapp.chains.multiNetwork.connection.withConnectionEnabled
import io.paritytech.polkadotapp.common.domain.model.AccountId
import io.paritytech.polkadotapp.common.utils.flatMap
import io.paritytech.polkadotapp.common.utils.progressStallReport.StalenessReportCollector
import io.paritytech.polkadotapp.common.utils.runCancellableCatching
import io.paritytech.polkadotapp.feature_balances_api.data.type.TokenBalanceTypeRegistry
import io.paritytech.polkadotapp.feature_people_api.domain.PeopleCheckMemberInRingUseCase
import io.paritytech.polkadotapp.feature_people_api.domain.useCase.ActivePeopleCollectionUseCase
import io.paritytech.polkadotapp.feature_pgas_api.domain.OnExistingAllocationStrategy
import io.paritytech.polkadotapp.feature_pgas_api.domain.PgasChainAssetProvider
import io.paritytech.polkadotapp.feature_pgas_api.domain.PgasClaimError
import io.paritytech.polkadotapp.feature_pgas_api.domain.PgasClaimSpec
import io.paritytech.polkadotapp.feature_pgas_api.domain.PgasClaimer
import timber.log.Timber
import javax.inject.Inject

/**
 * Gives an account of another app enough PGAS for its next fees on Asset Hub. The chain shows that some registered
 * person did it, not who: the account must never be logged or stored here, next to what identifies the user.
 */
class NetworkFeesSponsor @Inject constructor(
    private val pgasClaimer: PgasClaimer,
    private val pgasClaimSpec: PgasClaimSpec,
    private val pgasAssetProvider: PgasChainAssetProvider,
    private val balanceTypes: TokenBalanceTypeRegistry,
    private val activePeopleCollection: ActivePeopleCollectionUseCase,
    private val checkMemberInRing: PeopleCheckMemberInRingUseCase,
    private val dailyClaims: DailyFeeClaims,
    private val connectionRefCounter: ChainConnectionRefCounter,
    private val knownChains: KnownChains,
) {
    suspend fun ensureFunded(packageName: String, account: AccountId): FeedResult {
        return runCancellableCatching {
            connectionRefCounter.withConnectionEnabled(setOf(knownChains.assetHub, knownChains.people), CONNECTION_LABEL) {
                if (hasEnough(account)) Result.success(FeedResult.DONE) else claim(packageName, account)
            }
        }
            .flatMap { it }
            .onFailure { Timber.w(it, "Network fees were not claimed") }
            .getOrElse(::toFeedResult)
    }

    private suspend fun hasEnough(account: AccountId): Boolean {
        val asset = pgasAssetProvider.asset()
        val balance = balanceTypes.typeFor(asset).getBalance(account).transferable

        return balance >= pgasClaimSpec.currentClaimAmount(asset) * SUFFICIENT_PERCENT / 100
    }

    private suspend fun claim(packageName: String, account: AccountId): Result<FeedResult> {
        if (!dailyClaims.hasLeft(packageName)) return Result.success(FeedResult.DAILY_LIMIT)

        return activePeopleCollection.fetchActivePeopleCollection()
            .flatMap { collection -> checkMemberInRing.checkIncludes(collection) }
            .flatMap { isRegistered ->
                if (isRegistered) {
                    // Counted before it is sent: a claim that does not report back may still have been used.
                    dailyClaims.count(packageName)
                    with(StalenessReportCollector.NoOp) { pgasClaimer.claim(account, OnExistingAllocationStrategy.INCREASE) }
                        .map { FeedResult.DONE }
                } else {
                    Result.success(FeedResult.NOT_READY)
                }
            }
    }

    // The claimer looks for the first claim not used today, and finds none when the person has used them all.
    private fun toFeedResult(error: Throwable): FeedResult {
        val isUsedUp = error is PgasClaimError.NoAllocationAvailable && error.cause is NoSuchElementException
        return if (isUsedUp) FeedResult.DAILY_LIMIT else FeedResult.OFFLINE
    }

    private companion object {
        const val CONNECTION_LABEL = "NetworkFees"
        const val SUFFICIENT_PERCENT = 20
    }
}
