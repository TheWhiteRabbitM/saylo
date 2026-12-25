package io.paritytech.polkadotapp.database.encryption

import timber.log.Timber
import java.io.File
import java.io.FileOutputStream

internal interface DatabaseKeys {
    /** @throws Exception when there is a key but the phone cannot unlock it. */
    fun find(): ByteArray?

    fun create(): ByteArray
}

internal interface DatabaseCipher {
    /** Copies everything in [plain] to [target], encrypted, and fails unless the copy is complete. */
    fun export(plain: File, target: File, key: ByteArray)

    fun canOpen(database: File, key: ByteArray): Boolean
}

/**
 * Decides which key opens the database, and encrypts one left by an older version. The readable file is
 * replaced in a single step, only once its encrypted copy was checked, so messages survive a crash at any point.
 */
internal class DatabaseEncryption(
    private val database: File,
    private val keys: DatabaseKeys,
    private val cipher: DatabaseCipher,
) {
    /** @return the key to open the database with, or an empty one while it has to stay readable. */
    fun unlock(): ByteArray = when {
        database.length() == 0L || database.isReadable() -> runCatching(::encrypt)
            .onFailure { Timber.e(it, "The database stays unencrypted for now") }
            .getOrDefault(NO_KEY)

        else -> openEncrypted()
    }

    // Without this check a wrong key would look like a damaged database further on.
    private fun openEncrypted(): ByteArray {
        val key = checkNotNull(keys.find()) { "The key of the database is missing" }
        check(cipher.canOpen(database, key)) { "The key does not open the database" }
        return key
    }

    private fun encrypt(): ByteArray {
        val key = runCatching(keys::find).getOrNull() ?: keys.create()
        if (database.length() > 0) replaceWithEncrypted(key)
        return key
    }

    private fun replaceWithEncrypted(key: ByteArray) {
        val copy = database.sibling(COPY_SUFFIX)
        try {
            copy.delete()
            cipher.export(database, copy, key)
            check(cipher.canOpen(copy, key)) { "The encrypted copy does not open" }
            check(database.sibling("-wal").length() == 0L) { "Some messages are not in the main file yet" }
            FileOutputStream(copy, true).use { it.fd.sync() }

            SIDE_FILES.forEach { database.sibling(it).delete() }
            check(copy.renameTo(database)) { "The encrypted copy cannot take the place of the database" }
        } finally {
            copy.delete()
        }
    }

    private fun File.isReadable(): Boolean = inputStream().use { input ->
        val header = ByteArray(READABLE_HEADER.size)
        input.read(header) == header.size && header.contentEquals(READABLE_HEADER)
    }

    private fun File.sibling(suffix: String) = File(parentFile, name + suffix)

    private companion object {
        const val COPY_SUFFIX = ".encrypting"
        val NO_KEY = ByteArray(0)
        val SIDE_FILES = listOf("-wal", "-shm", "-journal")
        val READABLE_HEADER = "SQLite format 3\u0000".toByteArray()
    }
}
