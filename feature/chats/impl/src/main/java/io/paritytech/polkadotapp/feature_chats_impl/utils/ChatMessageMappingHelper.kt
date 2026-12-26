package io.paritytech.polkadotapp.feature_chats_impl.utils

import io.paritytech.polkadotapp.feature_chats_impl.domain.profile.SayLoPhotoLink
import io.paritytech.polkadotapp.common.R as RCommon
import dagger.hilt.android.qualifiers.ApplicationContext
import android.content.Context
import io.paritytech.polkadotapp.feature_chats_impl.domain.profile.SayLoMessageMeta
import io.paritytech.polkadotapp.feature_chats_impl.domain.lifecycle.SayLoMessageLifecycle
import io.paritytech.polkadotapp.chains.multiNetwork.chain.model.withAmount
import io.paritytech.polkadotapp.chains.network.binding.Balance
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessage
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageId
import io.paritytech.polkadotapp.feature_chats_api.presentation.model.ChatMessageUiModel
import io.paritytech.polkadotapp.feature_tokens_api.di.DigitalDollarChainAssetProvider
import io.paritytech.polkadotapp.feature_tokens_api.domain.ChainAssetProvider
import io.paritytech.polkadotapp.feature_tokens_api.presentation.mapper.TokenAmountMapper
import io.paritytech.polkadotapp.feature_tokens_api.presentation.model.TokenAmountModel
import javax.inject.Inject

class ChatMessageMappingHelper @Inject constructor(
    @param:DigitalDollarChainAssetProvider private val dollarAssetProvider: ChainAssetProvider,
    private val tokenAmountMapper: TokenAmountMapper,
    private val messageLifecycle: SayLoMessageLifecycle,
    @param:ApplicationContext private val appContext: Context,
) {
    /** Text to show for a message: without the invisible SayLo block, and empty while a view-once message is covered. */
    fun displayText(message: ChatMessage, text: String): String {
        if (messageLifecycle.isCovered(message.id)) return ""
        return SayLoPhotoLink.strip(SayLoMessageMeta.strip(text))
    }

    /** What a quote shows in place of a view-once message, or null for an ordinary one. */
    fun viewOnceQuote(messageId: ChatMessageId): String? {
        if (!messageLifecycle.isViewOnce(messageId) && !messageLifecycle.isSentViewOnce(messageId)) return null
        return appContext.getString(RCommon.string.view_once_notification)
    }

    suspend fun extractTokenAmount(paymentContent: ChatMessage.Content.CoinagePayment): TokenAmountModel {
        return extractTokenAmount(paymentContent.totalValue)
    }

    suspend fun extractTokenAmount(totalValue: Balance): TokenAmountModel {
        return dollarAssetProvider.extractAmount(totalValue)
    }

    suspend fun mapPaymentStatus(
        payment: ChatMessage.Content.CoinagePayment
    ): ChatMessageUiModel.CoinagePayment.Status {
        return when (val status = payment.status) {
            is ChatMessage.Content.CoinagePayment.Status.Detecting -> ChatMessageUiModel.CoinagePayment.Status.Detecting
            is ChatMessage.Content.CoinagePayment.Status.Detected ->
                ChatMessageUiModel.CoinagePayment.Status.Detected(dollarAssetProvider.extractAmount(status.amount))

            is ChatMessage.Content.CoinagePayment.Status.PartiallyClaimed ->
                ChatMessageUiModel.CoinagePayment.Status.PartiallyClaimed(dollarAssetProvider.extractAmount(status.claimed))

            is ChatMessage.Content.CoinagePayment.Status.Transferred ->
                ChatMessageUiModel.CoinagePayment.Status.Transferred(dollarAssetProvider.extractAmount(status.amount))
            is ChatMessage.Content.CoinagePayment.Status.FailedDetection -> ChatMessageUiModel.CoinagePayment.Status.FailedDetection
            is ChatMessage.Content.CoinagePayment.Status.FailedTransfer -> ChatMessageUiModel.CoinagePayment.Status.FailedTransfer
            is ChatMessage.Content.CoinagePayment.Status.Reclaiming -> ChatMessageUiModel.CoinagePayment.Status.Reclaiming

            is ChatMessage.Content.CoinagePayment.Status.Reclaimed -> if (status.amount == payment.totalValue) {
                ChatMessageUiModel.CoinagePayment.Status.Reclaimed
            } else {
                ChatMessageUiModel.CoinagePayment.Status.PartiallyReclaimed(dollarAssetProvider.extractAmount(status.amount))
            }
            is ChatMessage.Content.CoinagePayment.Status.ReclaimFailed -> ChatMessageUiModel.CoinagePayment.Status.ReclaimFailed
            is ChatMessage.Content.CoinagePayment.Status.ClaimWindowExpired -> ChatMessageUiModel.CoinagePayment.Status.ClaimWindowExpired
        }
    }

    private suspend fun ChainAssetProvider.extractAmount(balance: Balance): TokenAmountModel {
        val asset = this.asset()
        val assetWithAmount = asset.withAmount(balance)

        return tokenAmountMapper.mapFrom(assetWithAmount)
    }
}
