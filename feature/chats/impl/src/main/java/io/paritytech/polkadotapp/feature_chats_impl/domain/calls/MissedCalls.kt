package io.paritytech.polkadotapp.feature_chats_impl.domain.calls

import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessage
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageOrigin
import kotlin.time.Duration.Companion.minutes

// Without a push server a call can reach a sleeping phone long after the caller gave up.
private val MAX_RINGING_AGE = 3.minutes

internal fun ChatMessage.isTooOldToRing(now: Long): Boolean = now - timestamp > MAX_RINGING_AGE.inWholeMilliseconds

/** Calls that were already over when they reached this phone, so they never rang. */
internal fun List<ChatMessage>.missedCalls(now: Long): List<ChatMessage> {
    val closedOffers = mapNotNull { (it.content as? ChatMessage.Content.DataChannelClosed)?.offerMessageId }.toSet()

    return filter { message ->
        message.origin is ChatMessageOrigin.Contact &&
            message.content is ChatMessage.Content.DataChannelOffer &&
            (message.id in closedOffers || message.isTooOldToRing(now))
    }
}
