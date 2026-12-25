package io.paritytech.polkadotapp.feature_chats_api.domain.profile

import kotlinx.coroutines.flow.Flow

/** The short visible name a SayLo user shows to their contacts instead of the on-chain username. */
interface SayLoProfileRepository {
    fun observeMyNickname(): Flow<String?>

    /** Saves the name, or clears it when [nickname] is blank; contacts receive it with the next message sent to them. */
    suspend fun setMyNickname(nickname: String?)
}

const val SAYLO_NICKNAME_MAX_LENGTH = 24
