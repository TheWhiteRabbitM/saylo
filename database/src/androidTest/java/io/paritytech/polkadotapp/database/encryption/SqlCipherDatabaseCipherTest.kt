package io.paritytech.polkadotapp.database.encryption

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SqlCipherDatabaseCipherTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val file = context.getDatabasePath(NAME)
    private val cipher = SqlCipherDatabaseCipher()
    private val keys = KeystoreDatabaseKeys(context)

    @Before
    @After
    fun clean() {
        context.deleteDatabase(NAME)
        context.deleteSharedPreferences("saylo_database")
    }

    @Test
    fun encryptsAnExistingDatabaseWithoutLosingAnything() {
        file.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).run {
            enableWriteAheadLogging()
            execSQL("CREATE TABLE messages(id INTEGER PRIMARY KEY AUTOINCREMENT, text TEXT)")
            repeat(500) { execSQL("INSERT INTO messages(text) VALUES ('hello $it')") }
            version = 78
            close()
        }

        val key = DatabaseEncryption(file, keys, cipher).unlock()

        assertTrue(key.isNotEmpty())
        assertFalse(file.readBytes().decodeToString().contains("hello"))
        assertArrayEquals(key, DatabaseEncryption(file, keys, cipher).unlock())
        assertFalse(cipher.canOpen(file, "x'${"00".repeat(32)}'".toByteArray()))

        net.zetetic.database.sqlcipher.SQLiteDatabase.openOrCreateDatabase(file, key, null, null).run {
            assertEquals(78, version)
            query("SELECT count(*), max(text) FROM messages").use {
                it.moveToFirst()
                assertEquals(500, it.getInt(0))
                assertEquals("hello 99", it.getString(1))
            }
            close()
        }
    }

    private companion object {
        const val NAME = "encryption-test.db"
    }
}
