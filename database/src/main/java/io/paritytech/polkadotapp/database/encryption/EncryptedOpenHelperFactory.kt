package io.paritytech.polkadotapp.database.encryption

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

internal class EncryptedOpenHelperFactory(private val context: Context) : SupportSQLiteOpenHelper.Factory {
    override fun create(configuration: SupportSQLiteOpenHelper.Configuration): SupportSQLiteOpenHelper {
        val name = requireNotNull(configuration.name)

        return LazyOpenHelper(name) {
            val encryption = DatabaseEncryption(context.getDatabasePath(name), KeystoreDatabaseKeys(context), SqlCipherDatabaseCipher())
            SupportOpenHelperFactory(encryption.unlock()).create(configuration)
        }
    }
}

/** Room creates the helper on the main thread but opens the database on its own, which is where the slow part belongs. */
private class LazyOpenHelper(
    override val databaseName: String,
    private val open: () -> SupportSQLiteOpenHelper,
) : SupportSQLiteOpenHelper {
    private var helper: SupportSQLiteOpenHelper? = null
    private var isWriteAheadLogging = false

    override val writableDatabase: SupportSQLiteDatabase
        get() = opened().writableDatabase

    override val readableDatabase: SupportSQLiteDatabase
        get() = opened().readableDatabase

    @Synchronized
    override fun setWriteAheadLoggingEnabled(enabled: Boolean) {
        isWriteAheadLogging = enabled
        helper?.setWriteAheadLoggingEnabled(enabled)
    }

    @Synchronized
    override fun close() {
        helper?.close()
    }

    @Synchronized
    private fun opened(): SupportSQLiteOpenHelper = helper ?: open().also {
        it.setWriteAheadLoggingEnabled(isWriteAheadLogging)
        helper = it
    }
}
