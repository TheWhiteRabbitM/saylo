package io.paritytech.polkadotapp.feature_chats_impl.domain.profile

import io.paritytech.polkadotapp.feature_chats_api.domain.model.privacyKey
import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatId
import javax.inject.Inject
import javax.inject.Singleton

// SayLo: this build cannot wake the peer's phone, so the first send in each chat explains it once.
@Singleton
class SayLoNoPushHint @Inject constructor(
    @param:ApplicationContext context: Context,
) {
    private val prefs = context.getSharedPreferences("saylo_hints", Context.MODE_PRIVATE)

    fun takeFirstTime(chatId: ChatId): Boolean {
        val key = "no_push:${chatId.privacyKey()}"
        if (prefs.getBoolean(key, false)) return false
        prefs.edit().putBoolean(key, true).apply()
        return true
    }
}
