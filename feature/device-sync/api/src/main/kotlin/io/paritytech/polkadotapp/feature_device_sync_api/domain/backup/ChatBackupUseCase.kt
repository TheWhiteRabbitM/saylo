package io.paritytech.polkadotapp.feature_device_sync_api.domain.backup

import java.io.InputStream
import java.io.OutputStream

const val CHAT_BACKUP_MIN_PASSWORD_LENGTH = 10

class ChatBackupSummary(val contacts: Int, val messages: Int)

/**
 * @property reconnectNeeded this phone already had chats, so it kept its own key: contacts that only come from
 * the backup cannot be written to until a new chat request goes through.
 */
class ChatRestoreSummary(val contacts: Int, val messages: Int, val reconnectNeeded: Boolean)

class ChatBackupException(val reason: Reason, cause: Throwable? = null) : Exception(reason.name, cause) {
    enum class Reason { NOT_A_BACKUP, NEWER_VERSION, WRONG_PASSWORD, DAMAGED, OTHER_ACCOUNT, CONTACTS_UNAVAILABLE }
}

/** Saves the chats of this account to one password-protected file and brings them back. Photos and files are not included. */
interface ChatBackupUseCase {
    /** Does not close [output]. */
    suspend fun export(output: OutputStream, password: String, includeHiddenChats: Boolean): Result<ChatBackupSummary>

    /** Reads the whole file without changing anything. */
    suspend fun verify(open: () -> InputStream, password: String): Result<ChatBackupSummary>

    /** Checks the whole file first, then adds what is missing. Safe to run again after a failure. */
    suspend fun restore(open: () -> InputStream, password: String): Result<ChatRestoreSummary>
}
