package io.paritytech.polkadotapp.feature_chats_impl.domain.telegram

import kotlinx.serialization.Serializable

/** Everything SayLo keeps about Telegram. Stored encrypted as one piece. */
@Serializable
data class TelegramLink(
    val bot: TelegramBot?,
    val nextUpdateId: Long,
    val profile: TelegramProfile?,
    val candidate: TelegramProfile?,
    val refusedOwners: Set<Long>,
    /** Came through [candidate] before the user said whether it is their profile. */
    val unconfirmed: List<TelegramMessage>,
    val people: List<TelegramPerson>,
    val sent: List<TelegramSentMessage>,
    /** Messages on their way, and those whose fate is unknown because no answer came back. */
    val unsure: Set<String>,
) {
    companion object {
        val EMPTY = TelegramLink(
            bot = null,
            nextUpdateId = 0,
            profile = null,
            candidate = null,
            refusedOwners = emptySet(),
            unconfirmed = emptyList(),
            people = emptyList(),
            sent = emptyList(),
            unsure = emptySet(),
        )
    }

    fun personInRoom(roomId: String): TelegramPerson? = people.find { it.roomId == roomId }

    fun withPerson(person: TelegramPerson): TelegramLink = copy(
        people = people.filterNot { it.roomId == person.roomId } + person
    )
}

@Serializable
data class TelegramBot(
    val token: String,
    val id: Long,
    val username: String,
    val canConnectToProfile: Boolean,
)

@Serializable
data class TelegramProfile(
    val connectionId: String,
    val ownerId: Long,
    val name: String,
    val isEnabled: Boolean,
    val canReply: Boolean,
    val hasNeedlessRights: Boolean,
)

@Serializable
data class TelegramPerson(
    /** Random: it ends up in the chat's id, which other parts of the app keep outside the encrypted storage. */
    val roomId: String,
    val telegramChatId: Long,
    val name: String,
    val username: String?,
    val decision: Decision,
    val lastIncomingAtSeconds: Long,
    /** What they wrote while the user has not decided yet. */
    val held: List<TelegramMessage>,
) {
    enum class Decision { WAITING, ACCEPTED, IGNORED }
}

@Serializable
data class TelegramMessage(
    val connectionId: String,
    val telegramChatId: Long,
    val messageId: Long,
    val personName: String,
    val personUsername: String?,
    val isOutgoing: Boolean,
    val sentAtSeconds: Long,
    val replyTo: Long?,
    val text: String?,
    val kind: Kind,
) {
    enum class Kind { TEXT, PHOTO, VOICE, OTHER }
}

@Serializable
data class TelegramSentMessage(
    val roomId: String,
    val messageId: Long,
    val localId: String,
)
