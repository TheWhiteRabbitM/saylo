package io.paritytech.polkadotapp.feature_chats_impl.domain.telegram

import dagger.Lazy
import io.paritytech.polkadotapp.common.utils.runCancellableCatching
import io.paritytech.polkadotapp.feature_chats_api.domain.extension.CreateRoomRequest
import io.paritytech.polkadotapp.feature_chats_api.domain.extension.RoomMetadata
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatId
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessage
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageOrigin
import io.paritytech.polkadotapp.feature_chats_api.domain.model.isUser
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ChatRoomRepository
import io.paritytech.polkadotapp.feature_chats_impl.data.telegram.TelegramApiException
import io.paritytech.polkadotapp.feature_chats_impl.data.telegram.TelegramBotApi
import io.paritytech.polkadotapp.feature_chats_impl.data.telegram.TelegramChatDto
import io.paritytech.polkadotapp.feature_chats_impl.data.telegram.TelegramConnectionDto
import io.paritytech.polkadotapp.feature_chats_impl.data.telegram.TelegramDeletedDto
import io.paritytech.polkadotapp.feature_chats_impl.data.telegram.TelegramLinkStore
import io.paritytech.polkadotapp.feature_chats_impl.data.telegram.TelegramMessageDto
import io.paritytech.polkadotapp.feature_chats_impl.data.telegram.TelegramUpdateDto
import io.paritytech.polkadotapp.feature_chats_impl.domain.ChatEngine
import io.paritytech.polkadotapp.feature_chats_impl.domain.ChatMessageSaveConflictStrategy
import io.paritytech.polkadotapp.feature_chats_impl.domain.lifecycle.SayLoMessageLifecycle
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Turns what Telegram delivers into chats, but only for the confirmed profile and the people the user let in. */
@Singleton
class TelegramInbox @Inject constructor(
    private val store: TelegramLinkStore,
    private val api: TelegramBotApi,
    private val chatEngine: Lazy<ChatEngine>,
    private val chatRoomRepository: ChatRoomRepository,
    private val messageLifecycle: SayLoMessageLifecycle,
    private val texts: TelegramMessageTexts,
) {
    private val mutex = Mutex()

    /** A failure means the update was not taken in and has to be asked for again. */
    suspend fun receive(update: TelegramUpdateDto): Result<Unit> = exclusively {
        if (store.link.value.candidate == null) deliverUnconfirmed()
        update.connection?.let(::onConnection)
        update.message?.let { onMessage(it, isEdit = false) }
        update.editedMessage?.let { onMessage(it, isEdit = true) }
        update.deletedMessages?.let { onDeleted(it) }
    }

    suspend fun confirmProfile(): Result<Unit> = exclusively {
        val candidate = store.link.value.candidate ?: return@exclusively
        store.update { link ->
            // Chats of another Telegram account must not be continued from this one.
            val isSameOwner = link.profile == null || link.profile.ownerId == candidate.ownerId
            link.copy(
                profile = candidate,
                candidate = null,
                people = if (isSameOwner) link.people else emptyList(),
            )
        }
        deliverUnconfirmed()
    }

    private suspend fun deliverUnconfirmed() {
        store.link.value.unconfirmed.forEach { deliver(it) }
        store.update { it.copy(unconfirmed = emptyList()) }
    }

    suspend fun refuseProfile(): Result<Unit> = exclusively {
        store.update { link ->
            link.copy(
                refusedOwners = link.refusedOwners + setOfNotNull(link.candidate?.ownerId),
                candidate = null,
                unconfirmed = emptyList(),
            )
        }
    }

    suspend fun acceptPerson(roomId: String): Result<Unit> = exclusively {
        val person = store.link.value.personInRoom(roomId) ?: return@exclusively
        chatRoomRepository.createRoom(CreateRoomRequest(chatId = telegramChatIdFor(roomId), name = person.name, icon = null))
        person.held.forEach { save(person, it) }
        store.update { it.withPerson(person.copy(decision = TelegramPerson.Decision.ACCEPTED, held = emptyList())) }
    }

    suspend fun ignorePerson(roomId: String): Result<Unit> = exclusively {
        val person = store.link.value.personInRoom(roomId) ?: return@exclusively
        store.update { it.withPerson(person.copy(decision = TelegramPerson.Decision.IGNORED, held = emptyList())) }
    }

    suspend fun forgetIgnoredPeople(): Result<Unit> = exclusively {
        store.update { link -> link.copy(people = link.people.filterNot { it.decision == TelegramPerson.Decision.IGNORED }) }
    }

    /** Runs [block] while nothing is being received. */
    suspend fun exclusively(block: suspend () -> Unit): Result<Unit> = mutex.withLock { runCancellableCatching { block() } }

    private fun onConnection(connection: TelegramConnectionDto) = store.update { link ->
        val reported = connection.toProfile()
        when {
            reported.ownerId == link.profile?.ownerId ->
                if (reported.isEnabled || reported.connectionId == link.profile.connectionId) link.copy(profile = reported) else link

            link.profile?.isEnabled == true || reported.ownerId in link.refusedOwners -> link

            reported.ownerId == link.candidate?.ownerId -> when {
                reported.isEnabled -> link.copy(candidate = reported)
                reported.connectionId == link.candidate.connectionId -> link.copy(candidate = null, unconfirmed = emptyList())
                else -> link
            }

            reported.isEnabled && link.candidate == null -> link.copy(candidate = reported)
            else -> link
        }
    }

    private suspend fun onMessage(dto: TelegramMessageDto, isEdit: Boolean) {
        val connectionId = dto.connectionId ?: return
        if (!dto.chat.isPerson() || !learnConnection(connectionId)) return

        val link = store.link.value
        // Our own answers, which are already in the chat.
        if (dto.sentByBot != null && dto.sentByBot.id == link.bot?.id) return

        val owner = listOfNotNull(link.profile, link.candidate).first { it.connectionId == connectionId }
        val message = dto.toMessage(connectionId, owner.ownerId)
        when {
            owner != link.profile -> store.update { it.copy(unconfirmed = it.unconfirmed.withLatest(message)) }
            isEdit -> applyEdit(message)
            else -> deliver(message)
        }
    }

    /** False when the connection belongs to nobody we listen to. */
    private suspend fun learnConnection(connectionId: String): Boolean {
        if (store.link.value.knows(connectionId)) return true

        // The news of a connection is lost after a day like everything else, so it may have to be asked for.
        val token = store.link.value.bot?.token ?: return false
        api.getConnection(token, connectionId)
            .onSuccess(::onConnection)
            .onFailure { if (it !is TelegramApiException.Refused) throw it }

        return store.link.value.knows(connectionId)
    }

    private fun TelegramLink.knows(connectionId: String): Boolean =
        profile?.connectionId == connectionId || candidate?.connectionId == connectionId

    private suspend fun deliver(message: TelegramMessage) {
        val known = store.link.value.people.find { it.telegramChatId == message.telegramChatId }
        val person = (known ?: message.newPerson()).updatedBy(message)

        when (person.decision) {
            TelegramPerson.Decision.IGNORED -> return
            TelegramPerson.Decision.WAITING -> store.update { it.withPerson(person.copy(held = person.held.withLatest(message))) }
            TelegramPerson.Decision.ACCEPTED -> {
                save(person, message)
                if (known != null && known.name != person.name) {
                    chatRoomRepository.updateRoomMetadata(telegramChatIdFor(person.roomId), RoomMetadata(name = person.name, icon = null))
                }
                store.update { it.withPerson(person) }
            }
        }
    }

    private suspend fun save(person: TelegramPerson, message: TelegramMessage) {
        val saved = ChatMessage.new(
            messageId = telegramLocalId(person.roomId, message.messageId),
            chatId = telegramChatIdFor(person.roomId),
            content = ChatMessage.Content.Text(texts.textOf(message)),
            origin = message.origin(),
            status = if (message.isOutgoing) ChatMessage.Status.IS_SENT else ChatMessage.Status.NEW,
            replyToMessageId = message.replyTo?.let { localIdOf(person.roomId, it) },
        ).copy(timestamp = message.sentAtSeconds * 1000)

        chatEngine.get().saveMessage(saved, onConflict = ChatMessageSaveConflictStrategy.IGNORE)
    }

    private suspend fun applyEdit(message: TelegramMessage) {
        val person = store.link.value.people.find { it.telegramChatId == message.telegramChatId } ?: return
        if (person.decision != TelegramPerson.Decision.ACCEPTED) {
            if (person.held.any { it.messageId == message.messageId }) {
                store.update { it.withPerson(person.copy(held = person.held.withLatest(message))) }
            }
            return
        }

        val chatId = telegramChatIdFor(person.roomId)
        val localId = localIdOf(person.roomId, message.messageId)
        val current = chatEngine.get().findMessage(chatId, localId) ?: return
        val newText = texts.textOf(message)
        // Telegram also reports as an edit what does not change the words, such as a reaction or a link preview.
        val currentText = when (val content = current.content) {
            is ChatMessage.Content.Text -> content.text
            is ChatMessage.Content.RichText -> content.text
            else -> null
        }
        if (current.origin.isUser() != message.isOutgoing || currentText == newText) return

        chatEngine.get().saveRevision(
            messageId = localId,
            content = ChatMessage.Content.RichText(newText, emptyList()),
            chatId = chatId,
            timestamp = System.currentTimeMillis(),
        )
    }

    private suspend fun onDeleted(deleted: TelegramDeletedDto) {
        if (!store.link.value.knows(deleted.connectionId)) return
        val ids = deleted.messageIds.toSet()
        store.update { link ->
            link.copy(unconfirmed = link.unconfirmed.filterNot { it.telegramChatId == deleted.chat.id && it.messageId in ids })
        }

        val person = store.link.value.people.find { it.telegramChatId == deleted.chat.id } ?: return
        store.update { it.withPerson(person.copy(held = person.held.filterNot { held -> held.messageId in ids })) }

        val chatId = telegramChatIdFor(person.roomId)
        val messages = ids.mapNotNull { chatEngine.get().findMessage(chatId, localIdOf(person.roomId, it)) }
        if (messages.isNotEmpty()) messageLifecycle.deleteNow(messages)
    }

    private fun localIdOf(roomId: String, messageId: Long): String =
        store.link.value.sent.find { it.roomId == roomId && it.messageId == messageId }?.localId
            ?: telegramLocalId(roomId, messageId)

    private fun TelegramMessage.origin(): ChatMessageOrigin =
        if (isOutgoing) ChatMessageOrigin.User else ChatMessageOrigin.Extension(TELEGRAM_CHATS_ID)

    private fun TelegramMessage.newPerson() = TelegramPerson(
        roomId = UUID.randomUUID().toString(),
        telegramChatId = telegramChatId,
        name = personName,
        username = personUsername,
        decision = TelegramPerson.Decision.WAITING,
        lastIncomingAtSeconds = 0,
        held = emptyList(),
    )

    private fun TelegramPerson.updatedBy(message: TelegramMessage) = copy(
        name = message.personName,
        username = message.personUsername,
        lastIncomingAtSeconds = if (message.isOutgoing) lastIncomingAtSeconds else maxOf(lastIncomingAtSeconds, message.sentAtSeconds),
    )

    /** Replaces an earlier version of the same message, and drops the oldest ones past a limit. */
    private fun List<TelegramMessage>.withLatest(message: TelegramMessage): List<TelegramMessage> {
        val index = indexOfFirst { it.telegramChatId == message.telegramChatId && it.messageId == message.messageId }
        val updated = if (index < 0) this + message else toMutableList().also { it[index] = message }
        return updated.takeLast(MAX_HELD)
    }

    private fun TelegramConnectionDto.toProfile() = TelegramProfile(
        connectionId = id,
        ownerId = user.id,
        name = fullName(user.firstName, user.lastName),
        isEnabled = isEnabled,
        canReply = rights[RIGHT_TO_REPLY] == true,
        hasNeedlessRights = rights.any { (right, isGiven) -> isGiven && right != RIGHT_TO_REPLY },
    )

    private fun TelegramMessageDto.toMessage(connectionId: String, ownerId: Long) = TelegramMessage(
        connectionId = connectionId,
        telegramChatId = chat.id,
        messageId = messageId,
        personName = fullName(chat.firstName, chat.lastName),
        personUsername = chat.username,
        isOutgoing = from?.id == ownerId,
        sentAtSeconds = date,
        replyTo = replyTo?.messageId,
        text = text ?: caption,
        kind = when {
            text != null -> TelegramMessage.Kind.TEXT
            photo != null -> TelegramMessage.Kind.PHOTO
            voice != null -> TelegramMessage.Kind.VOICE
            else -> TelegramMessage.Kind.OTHER
        },
    )

    // Telegram itself writes from this account, and what it sends are mostly login codes.
    private fun TelegramChatDto.isPerson(): Boolean = type == PRIVATE_CHAT && id != TELEGRAM_SERVICE_ACCOUNT

    private fun fullName(firstName: String, lastName: String): String =
        withoutSayLoMarks("$firstName $lastName").trim().ifEmpty { UNNAMED }

    private companion object {
        const val PRIVATE_CHAT = "private"
        const val RIGHT_TO_REPLY = "can_reply"
        const val TELEGRAM_SERVICE_ACCOUNT = 777000L
        const val MAX_HELD = 300
        const val UNNAMED = "Telegram"
    }
}
