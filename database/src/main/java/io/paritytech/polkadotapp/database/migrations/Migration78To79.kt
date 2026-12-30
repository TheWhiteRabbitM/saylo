package io.paritytech.polkadotapp.database.migrations

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * A reaction is now told apart by its author too, so members of a group can choose the same emoji. SQLite cannot change
 * a primary key in place, so the table is copied.
 *
 * Received ids get a table of their own, which outlives the messages. It starts with those of the messages still here.
 */
class Migration78To79 : Migration(78, 79) {
    override fun migrate(db: SupportSQLiteDatabase) {
        copyReactions(db)
        createReceivedIds(db)
    }

    private fun copyReactions(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `chat_message_reactions_new` (
                `messageId` TEXT NOT NULL,
                `emoji` TEXT NOT NULL,
                `chatId` BLOB NOT NULL,
                `timestamp` INTEGER NOT NULL,
                `authorKey` BLOB NOT NULL,
                `origintype` TEXT NOT NULL,
                `originkey` BLOB,
                PRIMARY KEY(`messageId`, `emoji`, `origintype`, `authorKey`),
                FOREIGN KEY(`messageId`) REFERENCES `chat_messages`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            INSERT INTO `chat_message_reactions_new` (
                `messageId`, `emoji`, `chatId`, `timestamp`, `authorKey`, `origintype`, `originkey`
            )
            SELECT `messageId`, `emoji`, `chatId`, `timestamp`, COALESCE(`originkey`, X''), `origintype`, `originkey`
            FROM `chat_message_reactions`
            """.trimIndent()
        )

        db.execSQL("DROP TABLE `chat_message_reactions`")
        db.execSQL("ALTER TABLE `chat_message_reactions_new` RENAME TO `chat_message_reactions`")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_chat_message_reactions_chatId` ON `chat_message_reactions` (`chatId`)")
    }

    private fun createReceivedIds(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `received_chat_messages` (`messageId` TEXT NOT NULL, PRIMARY KEY(`messageId`))")
        db.execSQL("INSERT INTO `received_chat_messages` (`messageId`) SELECT `messageId` FROM `processed_chat_messages`")
    }
}
