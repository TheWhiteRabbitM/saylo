package io.paritytech.polkadotapp.feature_chats_impl.data.telegram

import io.paritytech.polkadotapp.common.utils.runCancellableCatching
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.Response
import okio.BufferedSink
import okio.IOException
import java.net.ConnectException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

sealed class TelegramApiException(message: String) : Exception(message) {
    /** Telegram answered no. */
    class Refused(val code: Int, val retryAfter: Duration?) : TelegramApiException("Telegram refused the request: $code")

    /** The request never left the phone. */
    class NotSent : TelegramApiException("Telegram could not be reached")

    /** The request may or may not have been carried out. */
    class NoAnswer : TelegramApiException("Telegram did not answer")
}

/**
 * The bot's token is part of every address. So this has a client of its own, without the logging of the shared one,
 * and no exception of OkHttp, which may quote the address, gets past it.
 */
@Singleton
class TelegramBotApi internal constructor(private val baseUrl: String) {
    @Inject
    constructor() : this(BASE_URL)

    private val json = Json { ignoreUnknownKeys = true }

    private val client = OkHttpClient.Builder()
        .connectTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .writeTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .followRedirects(false)
        .build()

    suspend fun getMe(token: String): Result<TelegramBotDto> = call(token, "getMe", TelegramBotDto.serializer()) {}

    suspend fun getConnection(token: String, connectionId: String): Result<TelegramConnectionDto> =
        call(token, "getBusinessConnection", TelegramConnectionDto.serializer()) {
            put("business_connection_id", connectionId)
        }

    suspend fun getUpdates(token: String, offset: Long, wait: Duration): Result<List<TelegramUpdate>> =
        call(token, "getUpdates", ListSerializer(JsonObject.serializer()), wait) {
            put("offset", offset)
            put("timeout", wait.inWholeSeconds)
            putJsonArray("allowed_updates") { ALLOWED_UPDATES.forEach { add(JsonPrimitive(it)) } }
        }.mapCatching { updates -> updates.map(::parseUpdate) }

    /** Returns the id Telegram gave to the message. */
    suspend fun sendMessage(token: String, connectionId: String, chatId: Long, text: String, replyTo: Long?): Result<Long> =
        call(token, "sendMessage", TelegramMessageDto.serializer()) {
            put("business_connection_id", connectionId)
            put("chat_id", chatId)
            put("text", text)
            if (replyTo != null) {
                putJsonObject("reply_parameters") {
                    put("message_id", replyTo)
                    put("allow_sending_without_reply", true)
                }
            }
        }.map { it.messageId }

    private fun parseUpdate(update: JsonObject) = TelegramUpdate(
        id = update.getValue("update_id").jsonPrimitive.long,
        content = runCatching { json.decodeFromJsonElement(TelegramUpdateDto.serializer(), update) }.getOrNull(),
    )

    private suspend fun <T> call(
        token: String,
        method: String,
        deserializer: DeserializationStrategy<T>,
        wait: Duration = Duration.ZERO,
        parameters: JsonObjectBuilder.() -> Unit,
    ): Result<T> = runCancellableCatching {
        val request = Request.Builder()
            .url("$baseUrl/bot$token/$method")
            .post(OneShotJsonBody(buildJsonObject(parameters).toString()))
            .build()
        val patientClient = client.newBuilder()
            .readTimeout(TIMEOUT_SECONDS + wait.inWholeSeconds, TimeUnit.SECONDS)
            .build()

        val answer = patientClient.newCall(request).await()
        val response = try {
            json.decodeFromString(TelegramResponse.serializer(), answer.body)
        } catch (_: IllegalArgumentException) {
            null
        }
        val result = response?.takeIf { it.ok }?.result

        when {
            result != null -> try {
                json.decodeFromJsonElement(deserializer, result)
            } catch (_: IllegalArgumentException) {
                throw TelegramApiException.NoAnswer()
            }
            response == null || answer.code >= SERVER_ERROR -> throw TelegramApiException.NoAnswer()
            else -> throw TelegramApiException.Refused(
                code = response.errorCode ?: answer.code,
                retryAfter = response.parameters?.retryAfterSeconds?.seconds,
            )
        }
    }

    private class Answer(val code: Int, val body: String)

    private suspend fun Call.await(): Answer = suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                continuation.resumeWith(Result.failure(e.toTelegramException()))
            }

            override fun onResponse(call: Call, response: Response) {
                try {
                    continuation.resume(response.use { Answer(it.code, it.body.string()) })
                } catch (_: IOException) {
                    continuation.resumeWith(Result.failure(TelegramApiException.NoAnswer()))
                }
            }
        })
    }

    private fun IOException.toTelegramException(): TelegramApiException = when (this) {
        is UnknownHostException, is ConnectException -> TelegramApiException.NotSent()
        else -> TelegramApiException.NoAnswer()
    }

    /** One-shot, so OkHttp never sends the same message again by itself. */
    private class OneShotJsonBody(content: String) : RequestBody() {
        private val bytes = content.encodeToByteArray()

        override fun contentType() = JSON_TYPE

        override fun contentLength() = bytes.size.toLong()

        override fun isOneShot() = true

        override fun writeTo(sink: BufferedSink) {
            sink.write(bytes)
        }
    }

    private companion object {
        const val BASE_URL = "https://api.telegram.org"
        const val TIMEOUT_SECONDS = 20L
        const val SERVER_ERROR = 500
        val JSON_TYPE = "application/json".toMediaType()
        val ALLOWED_UPDATES = listOf(
            "business_connection",
            "business_message",
            "edited_business_message",
            "deleted_business_messages",
        )
    }
}
