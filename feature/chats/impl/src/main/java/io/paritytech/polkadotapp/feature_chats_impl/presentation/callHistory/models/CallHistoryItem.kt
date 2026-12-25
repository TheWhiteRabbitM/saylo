package io.paritytech.polkadotapp.feature_chats_impl.presentation.callHistory.models

import androidx.compose.runtime.Immutable
import io.paritytech.polkadotapp.common.domain.model.Timestamp
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatId
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageId
import io.paritytech.polkadotapp.feature_chats_api.presentation.model.ChatMessageUiModel
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.models.ChatDisplayUiModel

@Immutable
class CallHistoryItem(
    val offerId: ChatMessageId,
    val chatId: ChatId,
    val display: ChatDisplayUiModel,
    val isOutgoing: Boolean,
    val isVideo: Boolean,
    val state: ChatMessageUiModel.Call.State,
    val timestamp: Timestamp,
)
