package io.paritytech.polkadotapp.feature_chats_impl.domain.pinned

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import io.paritytech.polkadotapp.common.domain.privacy.SayLoPrivacy
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatId
import io.paritytech.polkadotapp.feature_chats_api.domain.model.privacyKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Chats kept at the top of the list, the last pinned first. Known to this device only. */
@Singleton
class SayLoPinnedChats @Inject constructor(
    @ApplicationContext context: Context,
    private val privacy: SayLoPrivacy,
) {
    private val prefs = context.getSharedPreferences("saylo_pinned", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(prefs.getString(KEY, "")!!.split(',').filter { it.isNotEmpty() })

    fun observe(): StateFlow<List<String>> = state.asStateFlow()

    fun isPinned(chatId: ChatId): Boolean = chatId.privacyKey() in state.value

    /** Hidden chats don't count: a limit reached too early would give them away. */
    fun canPinMore(): Boolean = state.value.count { privacy.isChatVisible(it) } < MAX_PINNED

    /** False when there is no room for another one. */
    @Synchronized
    fun pin(chatId: ChatId): Boolean {
        if (isPinned(chatId)) return true
        if (!canPinMore()) return false
        write(listOf(chatId.privacyKey()) + state.value)
        return true
    }

    @Synchronized
    fun unpin(chatId: ChatId) {
        if (isPinned(chatId)) write(state.value - chatId.privacyKey())
    }

    private fun write(pinned: List<String>) {
        state.value = pinned
        prefs.edit().putString(KEY, pinned.joinToString(",")).apply()
    }

    companion object {
        const val MAX_PINNED = 5
        private const val KEY = "chats"
    }
}

/** Pinned items first, in the order of [pinned]; the others keep their order. */
internal fun <T> List<T>.pinnedFirst(pinned: List<String>, keyOf: (T) -> String): List<T> {
    val positions = pinned.withIndex().associate { (index, key) -> key to index }
    return sortedBy { positions[keyOf(it)] ?: Int.MAX_VALUE }
}
