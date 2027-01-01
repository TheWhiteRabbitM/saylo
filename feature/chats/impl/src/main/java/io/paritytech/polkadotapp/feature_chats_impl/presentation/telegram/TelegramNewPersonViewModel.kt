package io.paritytech.polkadotapp.feature_chats_impl.presentation.telegram

import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.paritytech.polkadotapp.common.domain.privacy.SayLoPrivacy
import io.paritytech.polkadotapp.common.domain.privacy.SayLoSessionMode
import io.paritytech.polkadotapp.common.presentation.screens.BaseViewModel
import io.paritytech.polkadotapp.common.utils.launchUnit
import io.paritytech.polkadotapp.common.utils.logFailure
import io.paritytech.polkadotapp.feature_chats_api.presentation.model.ChatFeedPayload
import io.paritytech.polkadotapp.feature_chats_impl.data.telegram.TelegramLinkStore
import io.paritytech.polkadotapp.feature_chats_impl.domain.telegram.TelegramInbox
import io.paritytech.polkadotapp.feature_chats_impl.domain.telegram.TelegramPerson
import io.paritytech.polkadotapp.feature_chats_impl.domain.telegram.telegramChatIdFor
import io.paritytech.polkadotapp.feature_chats_impl.ChatsRouter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import javax.inject.Inject

data class TelegramNewPersonUiState(val roomId: String, val name: String)

@HiltViewModel
class TelegramNewPersonViewModel @Inject constructor(
    private val inbox: TelegramInbox,
    private val router: ChatsRouter,
    store: TelegramLinkStore,
    privacy: SayLoPrivacy,
) : BaseViewModel() {
    /** Asked about again the next time the app starts. */
    private val postponed = MutableStateFlow<Set<String>>(emptySet())

    val person: StateFlow<TelegramNewPersonUiState?> = combine(store.link, postponed, privacy.mode) { link, later, mode ->
        link.people
            .firstOrNull { it.decision == TelegramPerson.Decision.WAITING && it.held.isNotEmpty() && it.roomId !in later }
            ?.takeIf { mode == SayLoSessionMode.NORMAL || mode == SayLoSessionMode.REVEALED }
            ?.let { TelegramNewPersonUiState(roomId = it.roomId, name = it.name) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun onOpen(person: TelegramNewPersonUiState) = launchUnit {
        inbox.acceptPerson(person.roomId)
            .logFailure("Telegram chat not opened")
            .onSuccess { router.openChatFeed(ChatFeedPayload.existingChat(telegramChatIdFor(person.roomId))) }
    }

    fun onIgnore(person: TelegramNewPersonUiState) = launchUnit {
        inbox.ignorePerson(person.roomId).logFailure("Telegram person not ignored")
    }

    fun onPostpone(person: TelegramNewPersonUiState) = postponed.update { it + person.roomId }
}
