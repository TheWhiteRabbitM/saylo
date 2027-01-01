package io.paritytech.polkadotapp.feature_chats_impl.data.telegram

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

@Serializable
class TelegramResponse(
    val ok: Boolean,
    val result: JsonElement? = null,
    @SerialName("error_code") val errorCode: Int? = null,
    val parameters: TelegramErrorParameters? = null,
)

@Serializable
class TelegramErrorParameters(
    @SerialName("retry_after") val retryAfterSeconds: Int? = null,
)

@Serializable
class TelegramBotDto(
    val id: Long,
    val username: String,
    @SerialName("can_connect_to_business") val canConnectToProfile: Boolean = false,
)

@Serializable
class TelegramUserDto(
    val id: Long,
    @SerialName("first_name") val firstName: String = "",
    @SerialName("last_name") val lastName: String = "",
)

@Serializable
class TelegramChatDto(
    val id: Long,
    val type: String,
    @SerialName("first_name") val firstName: String = "",
    @SerialName("last_name") val lastName: String = "",
    val username: String? = null,
)

@Serializable
class TelegramConnectionDto(
    val id: String,
    val user: TelegramUserDto,
    @SerialName("is_enabled") val isEnabled: Boolean,
    val rights: Map<String, Boolean> = emptyMap(),
)

@Serializable
class TelegramMessageDto(
    @SerialName("message_id") val messageId: Long,
    @SerialName("business_connection_id") val connectionId: String? = null,
    val date: Long = 0,
    val chat: TelegramChatDto,
    val from: TelegramUserDto? = null,
    @SerialName("sender_business_bot") val sentByBot: TelegramSenderBotDto? = null,
    @SerialName("reply_to_message") val replyTo: TelegramRepliedDto? = null,
    val text: String? = null,
    val caption: String? = null,
    val photo: JsonElement? = null,
    val voice: JsonObject? = null,
    val video: JsonObject? = null,
    @SerialName("video_note") val videoNote: JsonObject? = null,
    val sticker: JsonObject? = null,
)

@Serializable
class TelegramSenderBotDto(val id: Long)

@Serializable
class TelegramRepliedDto(@SerialName("message_id") val messageId: Long)

@Serializable
class TelegramDeletedDto(
    @SerialName("business_connection_id") val connectionId: String,
    val chat: TelegramChatDto,
    @SerialName("message_ids") val messageIds: List<Long>,
)

@Serializable
class TelegramUpdateDto(
    @SerialName("business_connection") val connection: TelegramConnectionDto? = null,
    @SerialName("business_message") val message: TelegramMessageDto? = null,
    @SerialName("edited_business_message") val editedMessage: TelegramMessageDto? = null,
    @SerialName("deleted_business_messages") val deletedMessages: TelegramDeletedDto? = null,
)

/** [content] is null when this version cannot read the update, which must not stop the ones after it. */
class TelegramUpdate(val id: Long, val content: TelegramUpdateDto?)
