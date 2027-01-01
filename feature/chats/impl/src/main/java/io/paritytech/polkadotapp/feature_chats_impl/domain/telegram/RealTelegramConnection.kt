package io.paritytech.polkadotapp.feature_chats_impl.domain.telegram

import io.paritytech.polkadotapp.common.utils.logFailure
import io.paritytech.polkadotapp.common.utils.mapError
import io.paritytech.polkadotapp.feature_chats_api.domain.telegram.TelegramConnectError
import io.paritytech.polkadotapp.feature_chats_api.domain.telegram.TelegramConnection
import io.paritytech.polkadotapp.feature_chats_api.domain.telegram.TelegramConnectionState
import io.paritytech.polkadotapp.feature_chats_api.domain.telegram.TelegramConnectionStep
import io.paritytech.polkadotapp.feature_chats_api.domain.telegram.TelegramProblem
import io.paritytech.polkadotapp.feature_chats_api.domain.usecase.DeleteRoomUseCase
import io.paritytech.polkadotapp.feature_chats_impl.data.telegram.TelegramApiException
import io.paritytech.polkadotapp.feature_chats_impl.data.telegram.TelegramBotApi
import io.paritytech.polkadotapp.feature_chats_impl.data.telegram.TelegramLinkStore
import io.paritytech.polkadotapp.feature_chats_impl.domain.pinned.SayLoPinnedChats
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import javax.inject.Inject

// What BotFather gives: the bot's number, a colon and the secret.
private val TOKEN_FORMAT = Regex("""\d{5,20}:[A-Za-z0-9_-]{30,100}""")

class RealTelegramConnection @Inject constructor(
    private val store: TelegramLinkStore,
    private val api: TelegramBotApi,
    private val inbox: TelegramInbox,
    private val receiver: TelegramReceiver,
    private val deleteRoom: DeleteRoomUseCase,
    private val pinnedChats: SayLoPinnedChats,
) : TelegramConnection {
    override fun observeState(): Flow<TelegramConnectionState> =
        combine(store.link, receiver.problem) { link, problem -> link.toState(problem) }.distinctUntilChanged()

    override suspend fun connect(token: String): Result<Unit> {
        val cleanToken = token.trim()
        if (!TOKEN_FORMAT.matches(cleanToken)) return Result.failure(TelegramConnectError.InvalidToken())

        return api.getMe(cleanToken)
            .map { me ->
                inbox.exclusively {
                    store.update { link ->
                        val isSameBot = link.bot?.id == me.id
                        link.copy(
                            bot = TelegramBot(
                                token = cleanToken,
                                id = me.id,
                                username = me.username,
                                canConnectToProfile = me.canConnectToProfile,
                            ),
                            nextUpdateId = if (isSameBot) link.nextUpdateId else 0,
                            refusedOwners = emptySet(),
                        )
                    }
                }
                Unit
            }
            .mapError { if (it is TelegramApiException.Refused) TelegramConnectError.InvalidToken() else TelegramConnectError.NoNetwork() }
    }

    override suspend fun confirmProfile() {
        inbox.confirmProfile().logFailure("Telegram profile not confirmed")
    }

    override suspend fun refuseProfile() {
        inbox.refuseProfile().logFailure("Telegram profile not refused")
    }

    override suspend fun forgetIgnoredPeople() {
        inbox.forgetIgnoredPeople().logFailure("Ignored Telegram people not forgotten")
    }

    override suspend fun disconnect(deleteChats: Boolean) {
        inbox.exclusively {
            val rooms = store.link.value.people.map { telegramChatIdFor(it.roomId) }
            store.update { link ->
                if (deleteChats) TelegramLink.EMPTY
                else link.copy(
                    bot = null,
                    nextUpdateId = 0,
                    profile = link.profile?.copy(isEnabled = false),
                    candidate = null,
                    unconfirmed = emptyList(),
                    people = link.people.filter { it.decision == TelegramPerson.Decision.ACCEPTED },
                )
            }
            if (deleteChats) {
                rooms.forEach { chatId ->
                    pinnedChats.unpin(chatId)
                    deleteRoom.invoke(chatId)
                }
            }
        }.logFailure("Telegram not disconnected completely")
    }

    private fun TelegramLink.toState(problem: TelegramProblem?): TelegramConnectionState {
        if (bot == null) return TelegramConnectionState.NotConnected

        return TelegramConnectionState.Connected(
            botUsername = bot.username,
            step = when {
                candidate != null -> TelegramConnectionStep.ConfirmProfile(candidate.name)
                !bot.canConnectToProfile -> TelegramConnectionStep.SecretaryModeOff
                profile?.isEnabled != true -> TelegramConnectionStep.WaitingForProfile
                else -> TelegramConnectionStep.Ready(
                    profileName = profile.name,
                    canReply = profile.canReply,
                    hasNeedlessRights = profile.hasNeedlessRights,
                )
            },
            problem = problem,
            hasIgnoredPeople = people.any { it.decision == TelegramPerson.Decision.IGNORED },
        )
    }
}
