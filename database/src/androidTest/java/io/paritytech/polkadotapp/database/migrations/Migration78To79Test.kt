package io.paritytech.polkadotapp.database.migrations

import android.content.ContentValues
import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteDatabase
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.paritytech.polkadotapp.database.AppDatabase
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class Migration78To79Test {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java
    )

    private lateinit var db: SupportSQLiteDatabase
    private lateinit var migratedDb: SupportSQLiteDatabase

    @Before
    fun setup() {
        db = helper.createDatabase(TEST_DB, 78)
        db.execSQL("PRAGMA foreign_keys = OFF")
    }

    @After
    fun tearDown() {
        if (::migratedDb.isInitialized) migratedDb.close()
    }

    @Test
    fun existingReactionsAreKeptWithTheirAuthor() {
        db.insertReaction(originType = "USER", originKey = null)
        db.insertReaction(originType = "CONTACT", originKey = ALICE)

        val migrated = migrate()

        assertEquals(1, migrated.count("chat_message_reactions", "origintype = 'USER' AND originkey IS NULL AND authorKey = X''"))
        assertEquals(1, migrated.count("chat_message_reactions", "origintype = 'CONTACT' AND originkey = X'01' AND authorKey = X'01'"))
    }

    @Test
    fun twoContactsCanChooseTheSameEmojiButEachOnlyOnce() {
        val migrated = migrate()

        migrated.insertReaction(originType = "CONTACT", originKey = ALICE, authorKey = ALICE)
        migrated.insertReaction(originType = "CONTACT", originKey = BOB, authorKey = BOB)

        assertEquals(2, migrated.count("chat_message_reactions"))
        assertThrows(SQLiteConstraintException::class.java) {
            migrated.insertReaction(originType = "CONTACT", originKey = ALICE, authorKey = ALICE)
        }
    }

    @Test
    fun processedMessagesCountAsReceived() {
        db.execSQL("INSERT INTO processed_chat_messages (messageId) VALUES ('message')")

        val migrated = migrate()

        assertEquals(1, migrated.count("processed_chat_messages", "messageId = 'message'"))
        assertEquals(1, migrated.count("received_chat_messages", "messageId = 'message'"))
    }

    private fun SupportSQLiteDatabase.insertReaction(originType: String, originKey: ByteArray?, authorKey: ByteArray? = null) {
        val values = ContentValues().apply {
            put("messageId", "message")
            put("emoji", "+")
            put("chatId", byteArrayOf(9))
            put("timestamp", 1L)
            put("origintype", originType)
            put("originkey", originKey)
            if (authorKey != null) put("authorKey", authorKey)
        }
        insert("chat_message_reactions", SQLiteDatabase.CONFLICT_ABORT, values)
    }

    private fun SupportSQLiteDatabase.count(table: String, where: String = "1"): Int {
        query("SELECT COUNT(*) FROM $table WHERE $where").use { cursor ->
            cursor.moveToFirst()
            return cursor.getInt(0)
        }
    }

    private fun migrate(): SupportSQLiteDatabase {
        db.close()
        migratedDb = helper.runMigrationsAndValidate(TEST_DB, 79, true, Migration78To79())
        return migratedDb
    }

    private companion object {
        const val TEST_DB = "migration-78-to-79-test"
        val ALICE = byteArrayOf(1)
        val BOB = byteArrayOf(2)
    }
}
