package io.paritytech.polkadotapp.feature_people_impl.domain.useCase

import io.paritytech.polkadotapp.chains.multiNetwork.ChainRegistry
import io.paritytech.polkadotapp.chains.multiNetwork.KnownChains
import io.paritytech.polkadotapp.chains.multiNetwork.chain.model.Chain
import io.paritytech.polkadotapp.common.data.cache.CacheableDataConsistency
import io.paritytech.polkadotapp.common.utils.flatMap
import io.paritytech.polkadotapp.common.utils.flowOfAll
import io.paritytech.polkadotapp.common.utils.runCancellableCatching
import io.paritytech.polkadotapp.feature_account_api.data.repository.AccountRepository
import io.paritytech.polkadotapp.feature_account_api.data.repository.getCandidateAccount
import io.paritytech.polkadotapp.feature_account_api.data.storage.accountSecrets.BandersnatchSecretsStorage
import io.paritytech.polkadotapp.feature_account_api.data.storage.accountSecrets.getMemberKey
import io.paritytech.polkadotapp.feature_members_api.data.model.RingPosition
import io.paritytech.polkadotapp.feature_members_api.data.repository.MembersRepository
import io.paritytech.polkadotapp.feature_people_api.domain.models.PersonhoodStatus
import io.paritytech.polkadotapp.feature_people_api.domain.useCase.PersonStatusUseCase
import io.paritytech.polkadotapp.feature_people_impl.data.repository.getPersonMember
import io.paritytech.polkadotapp.feature_people_impl.data.repository.subscribePersonMember
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

private val FETCH_TIMEOUT = 30.seconds

class RealPersonStatusUseCase @Inject constructor(
    private val membersRepository: MembersRepository,
    private val chainRegistry: ChainRegistry,
    private val knownChains: KnownChains,
    private val accountRepository: AccountRepository,
    private val bandersnatchSecretsStorage: BandersnatchSecretsStorage,
) : PersonStatusUseCase {
    override fun personhoodStatusFlow(): Flow<PersonhoodStatus> = flowOfAll {
        val chain = peopleChain()

        getCandidateMemberRecord(chain).map(::toStatus)
    }

    override suspend fun fetchPersonhoodStatus(): Result<PersonhoodStatus> {
        return withTimeoutOrNull(FETCH_TIMEOUT) {
            runCancellableCatching {
                val personKey = bandersnatchSecretsStorage.getMemberKey(accountRepository.getCandidateAccount().id)

                membersRepository.getPersonMember(knownChains.people, personKey, CacheableDataConsistency.CONSISTENT_WITH_REMOTE)
                    .map(::toStatus)
            }.flatMap { it }
        } ?: Result.failure(IOException("The chain did not say whether the user is a person"))
    }

    private fun toStatus(position: RingPosition?): PersonhoodStatus = when (position) {
        null -> PersonhoodStatus.NotPerson
        is RingPosition.Suspended -> PersonhoodStatus.Suspended
        is RingPosition.Onboarding -> PersonhoodStatus.Onboarding
        is RingPosition.Included -> PersonhoodStatus.Active
    }

    private fun getCandidateMemberRecord(chain: Chain): Flow<RingPosition?> {
        return flowOfAll {
            val account = accountRepository.getCandidateAccount()
            val personKey = bandersnatchSecretsStorage.getMemberKey(account.id)

            membersRepository.subscribePersonMember(
                chainId = chain.id,
                key = personKey,
                consistency = CacheableDataConsistency.CAN_BE_STALE,
            ).map { it.getOrNull() }
        }
    }

    private suspend fun peopleChain(): Chain {
        return chainRegistry.getChain(knownChains.people)
    }
}
