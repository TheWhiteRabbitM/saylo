package io.paritytech.polkadotapp.feature_chats_impl.presentation.feed

import io.paritytech.polkadotapp.feature_chats_impl.domain.telegram.isTelegramChat
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatId
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.SayLoGroupsExtension
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatVariant
import io.paritytech.polkadotapp.feature_chats_api.domain.model.OpenChatRequest
import io.paritytech.polkadotapp.feature_chats_api.presentation.model.AllowedMessageMenuAction
import io.paritytech.polkadotapp.feature_chats_api.presentation.model.ChatMessageUiModel
import io.paritytech.polkadotapp.feature_chats_api.presentation.model.isIncoming
import io.paritytech.polkadotapp.feature_chats_impl.domain.models.ChatUserInputState
import io.paritytech.polkadotapp.feature_chats_impl.domain.models.canSendMessage
import io.paritytech.polkadotapp.feature_chats_impl.domain.models.isPeerLeft
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.models.ChatMenuAction
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.models.ChatToolbarAction
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toPersistentList
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ChatMenuActionsProvider @Inject constructor() {
    fun getToolbarActions(chatRequest: OpenChatRequest, userInputState: ChatUserInputState, addMenuIconForcibly: Boolean): ImmutableList<ChatToolbarAction> {
        return when (chatRequest) {
            is OpenChatRequest.ExistingChat -> toolbarForExistingChat(chatRequest, userInputState, addMenuIconForcibly)
            is OpenChatRequest.StartChatWithContact -> toolbarForContact(userInputState)
        }
    }

    fun getChatMenuActions(userInputState: ChatUserInputState, chatId: ChatId, isPinned: Boolean, isHidden: Boolean, hasScheduled: Boolean): ImmutableList<ChatMenuAction> {
        val isGroup = SayLoGroupsExtension.groupIdOf(chatId) != null
        val isTelegram = chatId.isTelegramChat()
        return buildList {
            if (isGroup) {
                add(ChatMenuAction.GROUP_MEMBERS)
                if (userInputState.canSendMessage()) {
                    add(ChatMenuAction.NEW_POLL)
                    add(ChatMenuAction.DISAPPEARING)
                }
            } else if (!isTelegram) {
                add(ChatMenuAction.COPY_USERNAME)
                add(ChatMenuAction.SECURITY_CHECK)
                add(ChatMenuAction.DISAPPEARING)
            }
            add(if (isPinned) ChatMenuAction.UNPIN_CHAT else ChatMenuAction.PIN_CHAT)
            if (hasScheduled) add(ChatMenuAction.SCHEDULED_MESSAGES)
            add(if (isHidden) ChatMenuAction.UNHIDE_CHAT else ChatMenuAction.HIDE_CHAT)
            if (isGroup || isTelegram) return@buildList

            // Leave + Block only once established or peer-left; hidden while pending/blocked (matches iOS).
            if (userInputState.canSendMessage() || userInputState.isPeerLeft()) {
                add(ChatMenuAction.LEAVE_CHAT)
                add(ChatMenuAction.BLOCK_USER)
            }
        }.toPersistentList()
    }

    fun getMessageActions(message: ChatMessageUiModel, userInputState: ChatUserInputState): List<AllowedMessageMenuAction> {
        return buildList {
            userInputState.doWhenCanSendMessage {
                add(AllowedMessageMenuAction.Reply)
            }

            tryAddCopy(message)

            if (message.isForwardable()) add(AllowedMessageMenuAction.Forward(extractCopiableText(message)))

            userInputState.doWhenCanSendMessage {
                tryAddEdit(message)
            }

            tryAddEditHistory(message)

            if (message.isDeletable()) add(AllowedMessageMenuAction.Delete)
        }
    }

    /** What SayLo cannot carry out on Telegram is left out. */
    fun getTelegramMessageActions(
        message: ChatMessageUiModel,
        regularActions: List<AllowedMessageMenuAction>,
        userInputState: ChatUserInputState,
    ): List<AllowedMessageMenuAction> = buildList {
        if (message.status == ChatMessageUiModel.Status.FAILED && userInputState.canSendMessage()) add(AllowedMessageMenuAction.Resend)
        addAll(regularActions.filterNot { it is AllowedMessageMenuAction.Edit })
    }

    fun canLeaveMenuReactions(userInputState: ChatUserInputState): Boolean {
        return userInputState.canSendMessage()
    }

    private fun MutableList<AllowedMessageMenuAction>.tryAddCopy(message: ChatMessageUiModel) {
        val editableText = extractCopiableText(message) ?: return
        add(AllowedMessageMenuAction.Copy(editableText))
    }

    private fun MutableList<AllowedMessageMenuAction>.tryAddEdit(message: ChatMessageUiModel) {
        val editableText = extractEditableText(message) ?: return

        add(AllowedMessageMenuAction.Edit(editableText))
    }

    private fun MutableList<AllowedMessageMenuAction>.tryAddEditHistory(message: ChatMessageUiModel) {
        val isEditedTextMessage = message is ChatMessageUiModel.Text && message.isEdited
        val isEditedMultimediaMessage = message is ChatMessageUiModel.Multimedia && message.isEdited
        if (isEditedTextMessage || isEditedMultimediaMessage) {
            add(AllowedMessageMenuAction.ViewEditHistory)
        }
    }

    private fun ChatMessageUiModel.isForwardable(): Boolean = when (this) {
        is ChatMessageUiModel.Text -> true
        is ChatMessageUiModel.Multimedia -> isOpenable()
        is ChatMessageUiModel.Voice -> uri != null
        is ChatMessageUiModel.File -> uri != null

        is ChatMessageUiModel.ChatRequest,
        is ChatMessageUiModel.ChatAccepted,
        is ChatMessageUiModel.ContactAdded,
        is ChatMessageUiModel.Custom<*>,
        is ChatMessageUiModel.CoinagePayment,
        is ChatMessageUiModel.Unsupported,
        is ChatMessageUiModel.CompactionUnavailable,
        is ChatMessageUiModel.Call -> false
    }

    private fun ChatMessageUiModel.isDeletable(): Boolean = when (this) {
        is ChatMessageUiModel.Text,
        is ChatMessageUiModel.Multimedia,
        is ChatMessageUiModel.Voice,
        is ChatMessageUiModel.File -> true

        is ChatMessageUiModel.ChatRequest,
        is ChatMessageUiModel.ChatAccepted,
        is ChatMessageUiModel.ContactAdded,
        is ChatMessageUiModel.Custom<*>,
        is ChatMessageUiModel.CoinagePayment,
        is ChatMessageUiModel.Unsupported,
        is ChatMessageUiModel.CompactionUnavailable,
        is ChatMessageUiModel.Call -> false
    }

    private fun extractCopiableText(message: ChatMessageUiModel): String? {
        return when (message) {
            is ChatMessageUiModel.Text -> message.text
            is ChatMessageUiModel.Multimedia -> message.text
            is ChatMessageUiModel.File -> message.text
            is ChatMessageUiModel.ChatRequest -> message.welcomeText

            is ChatMessageUiModel.ChatAccepted,
            is ChatMessageUiModel.ContactAdded,
            is ChatMessageUiModel.Custom<*>,
            is ChatMessageUiModel.CoinagePayment,
            is ChatMessageUiModel.Voice,
            is ChatMessageUiModel.Unsupported,
            is ChatMessageUiModel.CompactionUnavailable,
            is ChatMessageUiModel.Call -> null
        }
    }

    private fun extractEditableText(message: ChatMessageUiModel): String? {
        if (message.isIncoming()) return null

        return when (message) {
            is ChatMessageUiModel.Text -> message.text
            is ChatMessageUiModel.Multimedia -> message.text

            is ChatMessageUiModel.ChatRequest,
            is ChatMessageUiModel.File,
            is ChatMessageUiModel.Voice,
            is ChatMessageUiModel.ChatAccepted,
            is ChatMessageUiModel.ContactAdded,
            is ChatMessageUiModel.Custom<*>,
            is ChatMessageUiModel.CoinagePayment,
            is ChatMessageUiModel.Unsupported,
            is ChatMessageUiModel.CompactionUnavailable,
            is ChatMessageUiModel.Call -> null
        }
    }

    private fun ChatUserInputState.doWhenCanSendMessage(action: () -> Unit) {
        if (canSendMessage()) action()
    }

    private fun toolbarForExistingChat(
        chatRequest: OpenChatRequest.ExistingChat,
        userInputState: ChatUserInputState,
        addMenuIconForcibly: Boolean
    ): ImmutableList<ChatToolbarAction> {
        return when (chatRequest.chatId.chatVariant()) {
            is ChatVariant.Contact -> toolbarForContact(userInputState)
            is ChatVariant.Extension -> toolbarForExtension(addMenuIconForcibly, chatRequest.chatId)
        }
    }

    private fun toolbarForContact(userInputState: ChatUserInputState): ImmutableList<ChatToolbarAction> {
        return buildList {
            if (userInputState is ChatUserInputState.SendMessage) {
                add(ChatToolbarAction.AUDIO_CALL)
                add(ChatToolbarAction.VIDEO_CALL)
            }
            if (userInputState !is ChatUserInputState.ChatRequestCancelled) {
                add(ChatToolbarAction.MENU)
            }
        }.toPersistentList()
    }

    private fun toolbarForExtension(addMenuIconForcibly: Boolean, chatId: ChatId): ImmutableList<ChatToolbarAction> {
        return buildList {
            if (addMenuIconForcibly || SayLoGroupsExtension.groupIdOf(chatId) != null || chatId.isTelegramChat()) {
                add(ChatToolbarAction.MENU)
            }
        }.toPersistentList()
    }
}
