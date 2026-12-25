package io.paritytech.polkadotapp.feature_chats_impl.domain.calls

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatId
import io.paritytech.polkadotapp.feature_chats_api.domain.model.privacyKey
import javax.inject.Inject
import javax.inject.Singleton

/** Calls go straight from phone to phone, so each contact learns our internet address. Said once per contact. */
@Singleton
class SayLoCallNotice @Inject constructor(
    @param:ApplicationContext context: Context,
) {
    private val prefs = context.getSharedPreferences("saylo_hints", Context.MODE_PRIVATE)

    fun isAccepted(chatId: ChatId): Boolean = prefs.getBoolean(chatId.key(), false)

    fun accept(chatId: ChatId) = prefs.edit().putBoolean(chatId.key(), true).apply()

    private fun ChatId.key() = "call_address:${privacyKey()}"
}
