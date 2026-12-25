package io.paritytech.polkadotapp.feature_chats_api.domain.model

/** Stable string form of a chat id for the SayLo privacy settings (hidden chats, timers). */
fun ChatId.privacyKey(): String = value.toString().lowercase()
