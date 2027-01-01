package io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.models

import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageId
import androidx.compose.runtime.Immutable
import io.paritytech.polkadotapp.feature_chats_api.domain.middleware.bot.CustomChatMenuRenderer
import io.paritytech.polkadotapp.feature_chats_api.presentation.model.MessageRevisionUiModel
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.utils.AttachmentResult
import kotlinx.collections.immutable.ImmutableList

sealed interface ChatMenuType {
    data class MainMenu(val actions: ImmutableList<ChatMenuAction>) : ChatMenuType
    data class LeaveConfirmation(val username: String) : ChatMenuType
    data class BlockConfirmation(val username: String) : ChatMenuType
    data class DeclineRequestConfirmation(val username: String) : ChatMenuType
    data class CancelRequestConfirmation(val username: String) : ChatMenuType
    data class MessageHistory(val current: MessageRevisionUiModel, val history: ImmutableList<MessageRevisionUiModel>) : ChatMenuType
    data class Custom(val renderer: CustomChatMenuRenderer) : ChatMenuType
    data class DeleteMessage(
        val messageId: ChatMessageId,
        val isGroup: Boolean,
        val canDeleteForMe: Boolean,
        val canDeleteForEveryone: Boolean,
    ) : ChatMenuType

    data object PrivacyDisclaimer : ChatMenuType
    data class DisappearingTimer(val currentSeconds: Int) : ChatMenuType
    data class SecurityCheck(val code: String, val verified: Boolean) : ChatMenuType
    data class CallNotice(val withVideo: Boolean) : ChatMenuType
    data object PollComposer : ChatMenuType
    data object SendOptions : ChatMenuType
    data class PhotoSendOptions(val photo: AttachmentResult) : ChatMenuType
    data class ScheduledMessages(val messages: ImmutableList<ScheduledMessageUiModel>) : ChatMenuType
    data object DiscardVoice : ChatMenuType
    data object HideNeedsPin : ChatMenuType
    data object NoPushInfo : ChatMenuType
    data object SendingStuck : ChatMenuType
    data class TelegramResend(val messageId: ChatMessageId) : ChatMenuType
}

@Immutable
data class ScheduledMessageUiModel(val id: String, val text: String, val sendAt: Long)

enum class ChatMenuAction {
    COPY_USERNAME,
    LEAVE_CHAT,
    BLOCK_USER,
    DISAPPEARING,
    HIDE_CHAT,
    UNHIDE_CHAT,
    PIN_CHAT,
    UNPIN_CHAT,
    SECURITY_CHECK,
    NEW_POLL,
    SCHEDULED_MESSAGES,
    GROUP_MEMBERS
}

enum class ChatToolbarAction {
    AUDIO_CALL,
    VIDEO_CALL,
    MENU
}

@Immutable
data class ChatMenuState(
    val isVisible: Boolean = false,
    val type: ChatMenuType? = null
)
