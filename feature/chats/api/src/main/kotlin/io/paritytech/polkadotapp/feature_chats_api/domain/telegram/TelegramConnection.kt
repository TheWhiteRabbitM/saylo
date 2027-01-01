package io.paritytech.polkadotapp.feature_chats_api.domain.telegram

import kotlinx.coroutines.flow.Flow

/** The user's own Telegram bot, through which SayLo continues the chats of their Telegram profile. */
interface TelegramConnection {
    fun observeState(): Flow<TelegramConnectionState>

    /** Fails with a [TelegramConnectError]. The [token] never leaves the phone except towards Telegram. */
    suspend fun connect(token: String): Result<Unit>

    suspend fun confirmProfile()

    suspend fun refuseProfile()

    /** People whose messages were being ignored are asked about again at their next message. */
    suspend fun forgetIgnoredPeople()

    /** Forgets the bot. The bot stays linked inside Telegram, where only the user can remove it. */
    suspend fun disconnect(deleteChats: Boolean)
}

sealed interface TelegramConnectionState {
    data object NotConnected : TelegramConnectionState

    data class Connected(
        val botUsername: String,
        val step: TelegramConnectionStep,
        val problem: TelegramProblem?,
        val hasIgnoredPeople: Boolean,
    ) : TelegramConnectionState
}

sealed interface TelegramConnectionStep {
    data object SecretaryModeOff : TelegramConnectionStep

    data object WaitingForProfile : TelegramConnectionStep

    /** Anyone can link the bot to their own profile, so the user has to recognize theirs. */
    data class ConfirmProfile(val profileName: String) : TelegramConnectionStep

    data class Ready(
        val profileName: String,
        val canReply: Boolean,
        val hasNeedlessRights: Boolean,
    ) : TelegramConnectionStep
}

enum class TelegramProblem { NO_NETWORK, TOKEN_REFUSED, USED_ELSEWHERE }

sealed class TelegramConnectError : Exception() {
    class InvalidToken : TelegramConnectError()
    class NoNetwork : TelegramConnectError()
}
