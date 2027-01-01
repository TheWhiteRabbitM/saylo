@file:OptIn(ExperimentalMaterial3Api::class)

package io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.compose.components.menu

import io.paritytech.polkadotapp.common.presentation.privacy.SayLoProtectedWindow
import androidx.compose.animation.AnimatedContent
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import io.paritytech.polkadotapp.design.components.bottomsheet.NovaBottomSheetDefaults
import io.paritytech.polkadotapp.design.components.bottomsheet.NovaModalBottomSheet
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.models.ChatMenuState
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.models.ChatMenuType

@Composable
fun ChatFeedMenu(
    state: ChatMenuState,
    onDismiss: () -> Unit,
    onCopyUsernameClick: () -> Unit,
    onLeaveChatRequest: () -> Unit,
    onLeaveChatConfirm: () -> Unit,
    onBlockUserRequest: () -> Unit,
    onBlockUserConfirm: () -> Unit,
    onDeclineChatRequestConfirm: () -> Unit,
    onCancelChatRequestConfirm: () -> Unit,
    sayLoCallbacks: SayLoMenuCallbacks,
) {
    NovaModalBottomSheet(
        isVisible = state.isVisible,
        onDismissRequest = onDismiss
    ) {
        SayLoProtectedWindow(onLocked = onDismiss)
        state.type?.let { type ->
            AnimatedContent(
                targetState = type,
                transitionSpec = { NovaBottomSheetDefaults.PAGE_TRANSITION_SPEC }
            ) {
                when (it) {
                    is ChatMenuType.MainMenu -> {
                        MainMenuContent(
                            type = it,
                            onDismiss = onDismiss,
                            onCopyUsernameClick = onCopyUsernameClick,
                            onLeaveChatClick = onLeaveChatRequest,
                            onBlockUserClick = onBlockUserRequest,
                            onSayLoAction = sayLoCallbacks.onAction,
                        )
                    }

                    is ChatMenuType.LeaveConfirmation -> {
                        LeaveConfirmationContent(
                            type = it,
                            onConfirm = onLeaveChatConfirm,
                            onCancel = onDismiss
                        )
                    }

                    is ChatMenuType.BlockConfirmation -> {
                        BlockConfirmationContent(
                            type = it,
                            onConfirm = onBlockUserConfirm,
                            onCancel = onDismiss
                        )
                    }

                    is ChatMenuType.DeclineRequestConfirmation -> {
                        DeclineRequestConfirmationContent(
                            type = it,
                            onConfirm = onDeclineChatRequestConfirm,
                            onKeep = onDismiss
                        )
                    }

                    is ChatMenuType.CancelRequestConfirmation -> {
                        CancelRequestConfirmationContent(
                            type = it,
                            onConfirm = onCancelChatRequestConfirm,
                            onKeep = onDismiss
                        )
                    }

                    is ChatMenuType.MessageHistory -> {
                        MessageHistoryContent(
                            type = it
                        )
                    }

                    is ChatMenuType.Custom -> {
                        it.renderer.DrawMenu(onDismiss = onDismiss)
                    }

                    is ChatMenuType.DisappearingTimer -> DisappearingTimerContent(
                        currentSeconds = it.currentSeconds,
                        mayLackSayLo = sayLoCallbacks.mayLackSayLo,
                        onSelected = sayLoCallbacks.onTimerSelected,
                        onDismiss = onDismiss,
                    )

                    is ChatMenuType.SecurityCheck -> SecurityCheckContent(
                        code = it.code,
                        verified = it.verified,
                        onVerifiedChange = sayLoCallbacks.onVerifiedChange,
                        onScan = sayLoCallbacks.onScanSecurityCode,
                        onDismiss = onDismiss,
                    )

                    is ChatMenuType.CallNotice -> CallNoticeContent(
                        onAccept = { sayLoCallbacks.onCallNoticeAccepted(it.withVideo) },
                        onDismiss = onDismiss,
                    )

                    ChatMenuType.PollComposer -> PollComposerContent(
                        onSubmit = sayLoCallbacks.onPollSubmit,
                        onDismiss = onDismiss,
                    )

                    is ChatMenuType.DeleteMessage -> DeleteMessageContent(
                        type = it,
                        onDeleteForMe = sayLoCallbacks.onDeleteForMe,
                        onDeleteForEveryone = sayLoCallbacks.onDeleteForEveryone,
                        onDismiss = onDismiss,
                    )

                    is ChatMenuType.ScheduledMessages -> ScheduledMessagesContent(
                        messages = it.messages,
                        onCancel = sayLoCallbacks.onCancelScheduled,
                        onDismiss = onDismiss,
                    )

                    ChatMenuType.DiscardVoice -> DiscardVoiceContent(
                        onConfirm = sayLoCallbacks.onDiscardVoiceConfirm,
                        onDismiss = onDismiss,
                    )

                    ChatMenuType.HideNeedsPin -> HideNeedsPinContent(onDismiss = onDismiss)

                    ChatMenuType.NoPushInfo -> NoPushInfoContent(onDismiss = onDismiss)

                    ChatMenuType.SendingStuck -> SendingStuckContent(onDismiss = onDismiss)

                    is ChatMenuType.TelegramResend -> TelegramResendContent(
                        onConfirm = sayLoCallbacks.onTelegramResendConfirm,
                        onDismiss = onDismiss,
                    )

                    ChatMenuType.SendOptions -> SendOptionsContent(
                        canViewOnce = sayLoCallbacks.canViewOnce,
                        mayLackSayLo = sayLoCallbacks.mayLackSayLo,
                        onViewOnce = sayLoCallbacks.onSendViewOnce,
                        onSchedule = sayLoCallbacks.onScheduleSend,
                        onDismiss = onDismiss,
                    )

                    is ChatMenuType.PhotoSendOptions -> PhotoSendOptionsContent(
                        mayLackSayLo = sayLoCallbacks.mayLackSayLo,
                        onSend = sayLoCallbacks.onSendPhoto,
                        onDismiss = onDismiss,
                    )

                    ChatMenuType.PrivacyDisclaimer -> {
                        PrivacyDisclaimerContent(onMakePrivateAgain = sayLoCallbacks.onMakePrivateAgain, onDismiss = onDismiss)
                    }
                }
            }
        }
    }
}
