package io.paritytech.polkadotapp.feature_chats_impl.data.model

import io.paritytech.polkadotapp.common.domain.model.toDataByteArray
import io.paritytech.polkadotapp.common.utils.InformationSize.Companion.bytes
import io.paritytech.polkadotapp.feature_chats_api.domain.model.Attachment
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatId
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessage
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageOrigin
import io.paritytech.polkadotapp.feature_chats_api.domain.model.HopTicket
import io.paritytech.polkadotapp.feature_chats_transport_protocol.scale.ChatMessageStatementContent
import io.paritytech.polkadotapp.feature_chats_transport_protocol.scale.FileMeta
import io.paritytech.polkadotapp.feature_chats_transport_protocol.scale.FileVariant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceAttachmentWireTest {
    @Test
    fun `audio travels as a video, so the Polkadot app can play it, and comes back as audio`() {
        val wire = wireContentOf("audio/mp4")

        assertTrue(metaOf(wire) is FileMeta.Video)
        assertEquals(generalMeta("audio/mp4"), receivedMetaOf(wire))
    }

    @Test
    fun `other files still travel as files`() {
        val wire = wireContentOf("application/pdf")

        assertTrue(metaOf(wire) is FileMeta.General)
        assertEquals(generalMeta("application/pdf"), receivedMetaOf(wire))
    }

    private fun wireContentOf(mimeType: String): ChatMessageStatementContent {
        val attachment = Attachment.Hosted(
            uri = null,
            identifier = ByteArray(32).toDataByteArray(),
            ticket = HopTicket.fromRaw(ByteArray(32)),
            nodeUrl = "wss://node",
            meta = generalMeta(mimeType),
        )
        val message = ChatMessage.new(
            chatId = ChatId.fromRawValue(ByteArray(0)),
            content = ChatMessage.Content.RichText(text = null, attachments = listOf(attachment)),
            origin = ChatMessageOrigin.User,
        )
        return message.toWireContent().getOrThrow()
    }

    private fun metaOf(wire: ChatMessageStatementContent): FileMeta {
        val attachment = (wire as ChatMessageStatementContent.RichText).content.attachments!!.single()
        return (attachment as FileVariant.P2PMixnet).file.meta
    }

    private fun receivedMetaOf(wire: ChatMessageStatementContent): Attachment.Meta {
        return (wire.toChatMessageContent() as ChatMessage.Content.RichText).attachments.single().meta
    }

    private fun generalMeta(mimeType: String) = Attachment.Meta.General(fileName = "", mimeType = mimeType, size = 1_000L.bytes)
}
