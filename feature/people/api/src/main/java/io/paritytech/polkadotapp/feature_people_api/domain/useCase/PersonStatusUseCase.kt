package io.paritytech.polkadotapp.feature_people_api.domain.useCase

import io.paritytech.polkadotapp.feature_people_api.domain.models.PersonhoodStatus
import io.paritytech.polkadotapp.feature_people_api.domain.models.isActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

interface PersonStatusUseCase {
    fun personhoodStatusFlow(): Flow<PersonhoodStatus>

    /**
     * Asks the chain. [personhoodStatusFlow] reads what the last sync saved, so on a phone where that sync
     * never ran it doesn't emit at all.
     */
    suspend fun fetchPersonhoodStatus(): Result<PersonhoodStatus>
}

suspend fun PersonStatusUseCase.isPersonhoodActive(): Boolean {
    return personhoodStatusFlow().first().isActive()
}
