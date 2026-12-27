package io.paritytech.polkadotapp.feature_chats_impl.presentation.feed

import io.mockk.mockk
import io.paritytech.polkadotapp.common.domain.model.toDataByteArray
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatId
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessage
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageOrigin
import io.paritytech.polkadotapp.feature_chats_api.domain.model.SAYLO_GROUP_MARKER
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.mappers.ChatMessageUiMapper
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class ChatMessageUiMapperTest {
    private val accountId = ByteArray(32) { 1 }.toDataByteArray()
    private val mapper = ChatMessageUiMapper(helper = mockk(relaxed = true), chatMenuActionsProvider = mockk(relaxed = true))

    @Test
    fun `messages that only serve groups never show up in the chat with a member`() = runTest {
        val invite = message("Join my group\n${SAYLO_GROUP_MARKER}eyJ2IjoxfQ==", ChatMessageOrigin.User)
        val answer = message("\n${SAYLO_GROUP_MARKER}eyJ2IjoxfQ==", ChatMessageOrigin.Contact(accountId))
        val hello = message("Hello", ChatMessageOrigin.User)

        val shown = mapper.map(
            messages = listOf(invite, answer, hello),
            originDisplayResolver = mockk(relaxed = true),
            reactions = emptyMap(),
            revisions = emptyMap(),
            peerSeenOrder = 0,
            reclaimRequestedMessageIds = emptySet(),
            userInputState = mockk(relaxed = true),
        )

        assertEquals(listOf(hello.id), shown.map { it.id })
    }

    private fun message(text: String, origin: ChatMessageOrigin) = ChatMessage.new(
        chatId = ChatId.fromContact(accountId),
        content = ChatMessage.Content.Text(text),
        origin = origin,
        status = ChatMessage.Status.NEW,
    )
}
