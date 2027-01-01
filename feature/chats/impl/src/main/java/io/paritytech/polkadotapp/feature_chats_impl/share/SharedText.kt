package io.paritytech.polkadotapp.feature_chats_impl.share

// Zero-width joiners stay: emoji and some languages need them.
private val HIDDEN_CHARACTERS = Regex("[\\p{Cf}\\p{Cc}&&[^\\u200C\\u200D\\n\\t]]")

/**
 * What another app may put in a chat: only what the user can see before sending it. SayLo's own messages start with a
 * hidden character, so what is left is always taken for plain text.
 */
internal fun sharedTextOrNull(text: CharSequence?): String? {
    return text?.toString()
        ?.replace(HIDDEN_CHARACTERS, "")
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
}
