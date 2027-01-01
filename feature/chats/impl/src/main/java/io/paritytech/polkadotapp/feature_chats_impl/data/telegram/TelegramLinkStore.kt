package io.paritytech.polkadotapp.feature_chats_impl.data.telegram

import io.paritytech.polkadotapp.common.data.storage.preferences.encrypted.EncryptedPreferences
import io.paritytech.polkadotapp.feature_chats_impl.domain.telegram.TelegramLink
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TelegramLinkStore @Inject constructor(
    private val preferences: EncryptedPreferences,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val state by lazy { MutableStateFlow(load()) }

    val link: StateFlow<TelegramLink> by lazy { state.asStateFlow() }

    @Synchronized
    fun update(change: (TelegramLink) -> TelegramLink) {
        val changed = change(state.value)
        if (changed == state.value) return
        preferences.putEncryptedString(KEY, json.encodeToString(TelegramLink.serializer(), changed))
        state.value = changed
    }

    private fun load(): TelegramLink = runCatching {
        preferences.getDecryptedString(KEY)?.let { json.decodeFromString(TelegramLink.serializer(), it) }
    }
        // The exception could quote what is stored.
        .onFailure { Timber.e("Telegram link could not be read: ${it.javaClass.simpleName}") }
        .getOrNull() ?: TelegramLink.EMPTY

    private companion object {
        const val KEY = "saylo_telegram_link"
    }
}
