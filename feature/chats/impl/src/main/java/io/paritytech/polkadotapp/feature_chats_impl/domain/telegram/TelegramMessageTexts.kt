package io.paritytech.polkadotapp.feature_chats_impl.domain.telegram

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import io.paritytech.polkadotapp.common.R as RCommon

private const val MAX_MESSAGE_LENGTH = 4096

// The characters SayLo hides its own instructions between, such as "view once" and group messages.
private val SAYLO_MARKS = Regex("[\u2063\u2064]")

/** Words that come from outside must not be able to give SayLo instructions, nor ours carry any out. */
internal fun withoutSayLoMarks(text: String): String = text.replace(SAYLO_MARKS, "")

internal fun telegramLocalId(roomId: String, messageId: Long) = "$roomId:$messageId"

/** Cuts what is too long for one Telegram message, between words where it can. */
internal fun splitForTelegram(text: String): List<String> = buildList {
    var rest = text.trim()
    while (rest.length > MAX_MESSAGE_LENGTH) {
        val head = rest.take(MAX_MESSAGE_LENGTH)
        val space = head.indexOfLast { it.isWhitespace() }
        val cut = when {
            space > MAX_MESSAGE_LENGTH / 2 -> space
            head.last().isHighSurrogate() -> MAX_MESSAGE_LENGTH - 1
            else -> MAX_MESSAGE_LENGTH
        }
        add(rest.take(cut).trim())
        rest = rest.drop(cut).trim()
    }
    if (rest.isNotEmpty()) add(rest)
}

class TelegramMessageTexts @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    fun textOf(message: TelegramMessage): String {
        val words = message.text?.let(::withoutSayLoMarks)?.takeIf { it.isNotBlank() }
        val notice = when (message.kind) {
            TelegramMessage.Kind.TEXT -> null
            TelegramMessage.Kind.PHOTO -> RCommon.string.telegram_message_photo
            TelegramMessage.Kind.VOICE -> RCommon.string.telegram_message_voice
            TelegramMessage.Kind.OTHER -> RCommon.string.telegram_message_other
        }
        return listOfNotNull(notice?.let(context::getString), words).joinToString("\n")
            .ifEmpty { context.getString(RCommon.string.telegram_message_other) }
    }
}
