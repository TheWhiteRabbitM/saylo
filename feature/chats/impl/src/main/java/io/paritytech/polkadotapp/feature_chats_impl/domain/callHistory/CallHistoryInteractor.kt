package io.paritytech.polkadotapp.feature_chats_impl.domain.callHistory

import io.paritytech.polkadotapp.feature_chats_impl.domain.calls.SayLoCallNotice
import io.paritytech.polkadotapp.feature_chats_impl.domain.models.InitiateCallResult
import io.paritytech.polkadotapp.feature_chats_api.domain.model.privacyKey
import kotlinx.coroutines.flow.combine
import io.paritytech.polkadotapp.common.domain.privacy.SayLoPrivacy
import io.paritytech.polkadotapp.common.data.memory.ComputationalScope
import io.paritytech.polkadotapp.feature_calls_api.domain.CallController
import io.paritytech.polkadotapp.feature_calls_api.domain.CallStateTracker
import io.paritytech.polkadotapp.feature_calls_api.domain.models.ActiveCallState
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatId
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessage
import io.paritytech.polkadotapp.feature_chats_impl.domain.ChatEngine
import io.paritytech.polkadotapp.feature_chats_impl.domain.models.Chat
import io.paritytech.polkadotapp.feature_chats_impl.domain.usecase.SubscribeActiveChatsUseCase
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

interface CallHistoryInteractor {
    context(scope: ComputationalScope)
    fun subscribeChats(): Flow<List<Chat>>

    context(scope: ComputationalScope)
    fun subscribeCallOffers(): Flow<List<ChatMessage>>

    context(scope: ComputationalScope)
    fun subscribeCallSignaling(): Flow<List<ChatMessage>>

    fun subscribeActiveCall(): Flow<ActiveCallState?>

    fun needsCallNotice(chatId: ChatId): Boolean

    fun startCall(chatId: ChatId, callerName: String, withVideo: Boolean): InitiateCallResult
}

class RealCallHistoryInteractor @Inject constructor(
    private val chatEngine: ChatEngine,
    private val callStateTracker: CallStateTracker,
    private val callController: CallController,
    private val subscribeActiveChats: SubscribeActiveChatsUseCase,
    private val privacy: SayLoPrivacy,
    private val callNotice: SayLoCallNotice,
) : CallHistoryInteractor {
    context(scope: ComputationalScope)
    override fun subscribeChats(): Flow<List<Chat>> = subscribeActiveChats()

    context(scope: ComputationalScope)
    override fun subscribeCallOffers(): Flow<List<ChatMessage>> = combine(
        chatEngine.subscribeCallOffers(),
        privacy.mode,
        privacy.hiddenChats,
    ) { offers, mode, hidden ->
        offers.filter { privacy.isChatVisible(it.chatId.privacyKey(), mode, hidden) }
    }

    context(scope: ComputationalScope)
    override fun subscribeCallSignaling(): Flow<List<ChatMessage>> = chatEngine.subscribeCallSignaling()

    override fun subscribeActiveCall(): Flow<ActiveCallState?> = callStateTracker.observeActiveCall()

    override fun needsCallNotice(chatId: ChatId): Boolean = !callNotice.isAccepted(chatId)

    override fun startCall(chatId: ChatId, callerName: String, withVideo: Boolean): InitiateCallResult {
        val activeCall = callStateTracker.getActiveCall()
        return when {
            activeCall == null -> {
                callController.initiateCall(chatId, callerName, withVideo)
                InitiateCallResult.DONE
            }

            activeCall.chatId == chatId -> {
                callController.openOngoingCallScreen()
                InitiateCallResult.DONE
            }

            else -> InitiateCallResult.BUSY_IN_ANOTHER_CHAT
        }
    }
}
