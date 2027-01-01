package io.paritytech.polkadotapp.feature_chats_impl.domain.telegram

import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatId
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatVariant
import io.paritytech.polkadotapp.feature_chats_impl.data.telegram.TelegramLinkStore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.transformLatest
import javax.inject.Inject
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

const val TELEGRAM_CHATS_ID = "SayLoTelegram"

/** Telegram lets a linked bot answer only for this long after the other person wrote. */
private val REPLY_WINDOW = 24.hours

// The phone's clock may be moved meanwhile, which a single long delay would not notice.
private val RECHECK_INTERVAL = 1.minutes

fun telegramChatIdFor(roomId: String): ChatId = ChatId.forExtensionRoom(TELEGRAM_CHATS_ID, roomId)

fun ChatId.telegramRoomId(): String? {
    val variant = chatVariant() as? ChatVariant.Extension ?: return null
    return variant.subRoomId?.takeIf { variant.extensionId == TELEGRAM_CHATS_ID }
}

fun ChatId.isTelegramChat(): Boolean = telegramRoomId() != null

enum class TelegramPauseReason { WAITING_FOR_THEM, NO_PERMISSION, DISCONNECTED }

class TelegramPause(val reason: TelegramPauseReason, val username: String?)

class TelegramChats @Inject constructor(
    private val store: TelegramLinkStore,
) {
    /** Null while the user can write in the chat. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observePause(chatId: ChatId): Flow<TelegramPause?> = store.link
        .transformLatest { link ->
            while (true) {
                emit(link.pauseIn(chatId))
                delay(RECHECK_INTERVAL)
            }
        }
        .distinctUntilChanged { old, new -> old?.reason == new?.reason && old?.username == new?.username }

    private fun TelegramLink.pauseIn(chatId: ChatId): TelegramPause? {
        val person = chatId.telegramRoomId()?.let(::personInRoom)
        val reason = when {
            bot == null || person == null || profile?.isEnabled != true -> TelegramPauseReason.DISCONNECTED
            !profile.canReply -> TelegramPauseReason.NO_PERMISSION
            System.currentTimeMillis() / 1000 >= person.lastIncomingAtSeconds + REPLY_WINDOW.inWholeSeconds -> TelegramPauseReason.WAITING_FOR_THEM
            else -> null
        }
        return reason?.let { TelegramPause(it, person?.username) }
    }
}
