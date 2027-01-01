package io.paritytech.polkadotapp.feature_chats_impl.domain.telegram

import io.paritytech.polkadotapp.feature_chats_api.domain.extension.ChatExtension
import io.paritytech.polkadotapp.feature_chats_api.domain.extension.ChatExtensionContext
import io.paritytech.polkadotapp.feature_chats_api.domain.extension.DefaultRoomMetadata
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Shows the Telegram chats in the chat list and the regular chat feed. Nothing in them goes through the Polkadot network. */
class TelegramChatsExtension @Inject constructor(
    private val chats: TelegramChats,
    private val receiver: TelegramReceiver,
    private val sender: TelegramSender,
) : ChatExtension {
    override val id = TELEGRAM_CHATS_ID

    override val defaultRoomMetadata = DefaultRoomMetadata(name = "Telegram", icon = null)

    override val activationStateExternallyControlled: Boolean = false

    context(chatExtensionContext: ChatExtensionContext)
    override fun startGlobalWork() {
        chatExtensionContext.scope.launch {
            sender.giveUpInterrupted()
            receiver.receiveWhileOpen()
        }
    }

    override fun observeUserInputAllowed(chatId: ChatId): Flow<Boolean> =
        chats.observePause(chatId).map { it == null }.distinctUntilChanged()
}
