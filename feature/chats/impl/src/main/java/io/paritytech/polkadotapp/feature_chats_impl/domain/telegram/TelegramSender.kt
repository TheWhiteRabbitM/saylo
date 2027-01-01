package io.paritytech.polkadotapp.feature_chats_impl.domain.telegram

import dagger.Lazy
import io.paritytech.polkadotapp.common.utils.flatRecover
import io.paritytech.polkadotapp.common.utils.runCancellableCatching
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatId
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessage
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageId
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageOrigin
import io.paritytech.polkadotapp.feature_chats_impl.data.telegram.TelegramApiException
import io.paritytech.polkadotapp.feature_chats_impl.data.telegram.TelegramBotApi
import io.paritytech.polkadotapp.feature_chats_impl.data.telegram.TelegramLinkStore
import io.paritytech.polkadotapp.feature_chats_impl.domain.ChatEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.minutes

@Singleton
class TelegramSender @Inject constructor(
    private val store: TelegramLinkStore,
    private val api: TelegramBotApi,
    private val chatEngine: Lazy<ChatEngine>,
) : CoroutineScope by CoroutineScope(SupervisorJob() + Dispatchers.Default) {
    private val queue = Mutex()
    private val onTheirWay = ConcurrentHashMap.newKeySet<ChatMessageId>()

    /** Returns once the text is in the chat; its mark tells later whether Telegram took it. */
    suspend fun sendText(chatId: ChatId, text: String, replyTo: ChatMessageId?): Result<Unit> = runCancellableCatching {
        val parts = splitForTelegram(withoutSayLoMarks(text)).mapIndexed { index, part ->
            ChatMessage.new(
                messageId = UUID.randomUUID().toString(),
                chatId = chatId,
                content = ChatMessage.Content.Text(part),
                origin = ChatMessageOrigin.User,
                status = ChatMessage.Status.PROCESSING,
                replyToMessageId = replyTo.takeIf { index == 0 },
            )
        }
        parts.forEach { part ->
            markUnsure(part.id)
            chatEngine.get().saveMessage(part)
        }
        launchDelivery(parts)
    }

    /** True when the message may have reached Telegram although no answer came back. */
    fun mayHaveArrived(messageId: ChatMessageId): Boolean = messageId in store.link.value.unsure

    suspend fun resend(chatId: ChatId, messageId: ChatMessageId): Result<Unit> = runCancellableCatching {
        val message = chatEngine.get().findMessage(chatId, messageId) ?: return@runCancellableCatching
        if (message.status != ChatMessage.Status.DELIVERY_FAILED || !onTheirWay.add(messageId)) return@runCancellableCatching

        markUnsure(messageId)
        chatEngine.get().updateMessageStatus(messageId, ChatMessage.Status.PROCESSING)
        launchDelivery(listOf(message))
    }

    /** What was being sent when the app was closed is shown as failed, and the user decides about it. */
    suspend fun giveUpInterrupted() {
        val interrupted = store.link.value.unsure - onTheirWay
        interrupted.forEach { chatEngine.get().updateMessageStatus(it, ChatMessage.Status.DELIVERY_FAILED) }
    }

    private fun launchDelivery(messages: List<ChatMessage>): Job {
        onTheirWay += messages.map { it.id }
        return launch {
            queue.withLock { messages.forEach { deliver(it) } }
        }
    }

    private suspend fun deliver(message: ChatMessage) {
        post(message)
            .flatRecover { error ->
                val retryAfter = (error as? TelegramApiException.Refused)?.retryAfter
                if (retryAfter == null || retryAfter > LONGEST_WAIT) return@flatRecover Result.failure(error)
                delay(retryAfter)
                post(message)
            }
            .onSuccess { telegramId ->
                store.update { link ->
                    val sent = TelegramSentMessage(roomId = message.chatId.telegramRoomId().orEmpty(), messageId = telegramId, localId = message.id)
                    link.copy(sent = (link.sent + sent).takeLast(MAX_SENT), unsure = link.unsure - message.id)
                }
                chatEngine.get().updateMessageStatus(message.id, ChatMessage.Status.IS_SENT)
            }
            .onFailure { error ->
                Timber.w(error, "Telegram message not sent")
                if (error !is TelegramApiException.NoAnswer) store.update { it.copy(unsure = it.unsure - message.id) }
                chatEngine.get().updateMessageStatus(message.id, ChatMessage.Status.DELIVERY_FAILED)
            }
        onTheirWay -= message.id
    }

    private suspend fun post(message: ChatMessage): Result<Long> {
        val link = store.link.value
        val person = message.chatId.telegramRoomId()?.let(link::personInRoom)
        val text = (message.content as? ChatMessage.Content.Text)?.text
        if (link.bot == null || link.profile == null || person == null || text == null) {
            return Result.failure(TelegramApiException.NotSent())
        }

        return api.sendMessage(
            token = link.bot.token,
            connectionId = link.profile.connectionId,
            chatId = person.telegramChatId,
            text = text,
            replyTo = message.replyToMessageId?.let { link.telegramIdOf(person.roomId, it) },
        )
    }

    private fun TelegramLink.telegramIdOf(roomId: String, localId: ChatMessageId): Long? =
        sent.find { it.localId == localId }?.messageId
            ?: localId.takeIf { it.startsWith("$roomId:") }?.substringAfter(':')?.toLongOrNull()

    private fun markUnsure(messageId: ChatMessageId) = store.update { it.copy(unsure = it.unsure + messageId) }

    private companion object {
        const val MAX_SENT = 1000
        val LONGEST_WAIT = 1.minutes
    }
}
