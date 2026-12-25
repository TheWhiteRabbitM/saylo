package io.paritytech.polkadotapp.database.encryption

import net.zetetic.database.DatabaseErrorHandler
import net.zetetic.database.sqlcipher.SQLiteDatabase
import timber.log.Timber
import java.io.File

internal class SqlCipherDatabaseCipher : DatabaseCipher {
    init {
        System.loadLibrary("sqlcipher")
    }

    private val keepDamagedFile = DatabaseErrorHandler { _, error -> Timber.e(error, "Database cannot be read") }

    override fun export(plain: File, target: File, key: ByteArray) = open(plain, ByteArray(0)) {
        check(number("PRAGMA wal_checkpoint(TRUNCATE)") == 0L) { "The database is in use" }

        rawExecSQL("ATTACH DATABASE '${target.path.replace("'", "''")}' AS encrypted KEY \"${key.decodeToString()}\"")
        query("SELECT sqlcipher_export('encrypted')").use { it.moveToFirst() }
        rawExecSQL("PRAGMA encrypted.user_version = $version")

        tables().forEach { table ->
            check(number("SELECT count(*) FROM main.`$table`") == number("SELECT count(*) FROM encrypted.`$table`")) {
                "Table $table was not copied whole"
            }
        }
        rawExecSQL("DETACH DATABASE encrypted")
    }

    override fun canOpen(database: File, key: ByteArray): Boolean = runCatching {
        open(database, key) { check(tables().isNotEmpty()) }
    }.onFailure { Timber.e(it, "Database does not open") }.isSuccess

    private fun <T> open(file: File, key: ByteArray, action: SQLiteDatabase.() -> T): T {
        val database = SQLiteDatabase.openDatabase(file.path, key, null, SQLiteDatabase.OPEN_READWRITE, keepDamagedFile, null)
        try {
            return database.action()
        } finally {
            database.close()
        }
    }

    private fun SQLiteDatabase.number(sql: String): Long = query(sql).use { cursor ->
        check(cursor.moveToFirst()) { "No answer to: $sql" }
        cursor.getLong(0)
    }

    private fun SQLiteDatabase.tables(): List<String> =
        query("SELECT name FROM main.sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%'").use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }
        }
}
