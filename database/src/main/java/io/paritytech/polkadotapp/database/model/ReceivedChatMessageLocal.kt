package io.paritytech.polkadotapp.database.model

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Unlike [ProcessedChatMessageLocal], stays after the message is deleted. */
@Entity(tableName = "received_chat_messages")
class ReceivedChatMessageLocal(
    @PrimaryKey val messageId: String
)
