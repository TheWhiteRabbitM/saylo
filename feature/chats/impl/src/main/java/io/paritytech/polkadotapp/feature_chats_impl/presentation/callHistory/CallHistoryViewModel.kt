package io.paritytech.polkadotapp.feature_chats_impl.presentation.callHistory

import io.paritytech.polkadotapp.common.utils.launchUnit
import io.paritytech.polkadotapp.feature_chats_impl.presentation.error.BusyInAnotherChatPresentationError
import io.paritytech.polkadotapp.feature_chats_impl.domain.models.InitiateCallResult
import io.paritytech.polkadotapp.common.utils.permissions.PermissionResult
import io.paritytech.polkadotapp.common.utils.permissions.PermissionAsker
import android.Manifest
import dagger.hilt.android.lifecycle.HiltViewModel
import io.paritytech.polkadotapp.common.presentation.loading.LoadingState
import io.paritytech.polkadotapp.common.presentation.screens.BaseViewModel
import io.paritytech.polkadotapp.common.utils.inBackground
import io.paritytech.polkadotapp.common.utils.withLoading
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessage
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageDirection
import io.paritytech.polkadotapp.feature_chats_api.domain.model.direction
import io.paritytech.polkadotapp.feature_chats_api.presentation.model.ChatFeedPayload
import io.paritytech.polkadotapp.feature_chats_impl.ChatsRouter
import io.paritytech.polkadotapp.feature_chats_impl.domain.callHistory.CallHistoryInteractor
import io.paritytech.polkadotapp.feature_chats_impl.presentation.callHistory.models.CallHistoryItem
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.models.toUi
import io.paritytech.polkadotapp.feature_chats_impl.presentation.util.buildCallResolutionContext
import io.paritytech.polkadotapp.feature_chats_impl.presentation.util.resolveCallState
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class CallHistoryViewModel @Inject constructor(
    private val interactor: CallHistoryInteractor,
    private val router: ChatsRouter,
    private val permissionAsker: PermissionAsker,
) : BaseViewModel() {
    val state: StateFlow<LoadingState<ImmutableList<CallHistoryItem>>> = combine(
        interactor.subscribeChats(),
        interactor.subscribeCallOffers(),
        interactor.subscribeCallSignaling(),
        interactor.subscribeActiveCall(),
    ) { chats, offers, signaling, activeCall ->
        val chatsById = chats.associateBy { it.id }
        val callContext = buildCallResolutionContext(signaling, activeCall)

        offers
            .sortedByDescending { it.timestampInstant }
            .mapNotNull { offer ->
                val chat = chatsById[offer.chatId] ?: return@mapNotNull null
                val content = offer.content as? ChatMessage.Content.DataChannelOffer ?: return@mapNotNull null

                CallHistoryItem(
                    offerId = offer.id,
                    chatId = chat.id,
                    display = chat.display.toUi(),
                    isOutgoing = offer.direction == ChatMessageDirection.OUTGOING,
                    isVideo = content.purpose == ChatMessage.Content.DataChannelOffer.Purpose.VIDEO_CALL,
                    state = resolveCallState(offer, callContext),
                    timestamp = offer.timestampInstant.toEpochMilliseconds(),
                )
            }
            .toImmutableList()
    }
        .withLoading()
        .inBackground()
        .stateIn(
            scope = this,
            started = SharingStarted.Eagerly,
            initialValue = LoadingState.Loading
        )

    fun onItemClick(item: CallHistoryItem) {
        router.openChatFeed(ChatFeedPayload.existingChat(item.chatId))
    }

    fun onCallBackClick(item: CallHistoryItem) = launchUnit {
        // The chat explains what the contact will learn before the first call.
        if (interactor.needsCallNotice(item.chatId)) {
            onItemClick(item)
            return@launchUnit
        }

        val permissions = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            if (item.isVideo) add(Manifest.permission.CAMERA)
        }
        if (permissionAsker.askPermission(*permissions.toTypedArray()) != PermissionResult.GRANTED) return@launchUnit

        when (interactor.startCall(item.chatId, item.display.username, item.isVideo)) {
            InitiateCallResult.DONE -> Unit
            InitiateCallResult.BUSY_IN_ANOTHER_CHAT -> showPresentationError(BusyInAnotherChatPresentationError())
        }
    }
}
