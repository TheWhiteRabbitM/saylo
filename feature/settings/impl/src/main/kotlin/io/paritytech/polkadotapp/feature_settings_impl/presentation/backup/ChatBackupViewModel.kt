package io.paritytech.polkadotapp.feature_settings_impl.presentation.backup

import io.paritytech.polkadotapp.tools_authentication_api.domain.BiometricsService
import io.paritytech.polkadotapp.common.domain.privacy.SayLoPinKind
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import io.paritytech.polkadotapp.common.domain.privacy.SayLoPrivacy
import io.paritytech.polkadotapp.common.domain.privacy.SayLoSessionMode
import io.paritytech.polkadotapp.common.presentation.screens.BaseViewModel
import io.paritytech.polkadotapp.feature_device_sync_api.domain.backup.ChatBackupException
import io.paritytech.polkadotapp.feature_device_sync_api.domain.backup.ChatBackupSummary
import io.paritytech.polkadotapp.feature_device_sync_api.domain.backup.ChatBackupUseCase
import io.paritytech.polkadotapp.feature_device_sync_api.domain.backup.ChatRestoreSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.IOException
import javax.inject.Inject

sealed interface ChatBackupUiState {
    data object Idle : ChatBackupUiState

    data object AskPin : ChatBackupUiState

    data object AskNewPassword : ChatBackupUiState

    data object AskFilePassword : ChatBackupUiState

    data class Working(val isRestoring: Boolean) : ChatBackupUiState

    data class Saved(val summary: ChatBackupSummary) : ChatBackupUiState

    data class Restored(val summary: ChatRestoreSummary) : ChatBackupUiState

    data object NothingToSave : ChatBackupUiState

    /** @property reason null when the cause is not the backup itself, such as a full disk. */
    data class Failed(val isRestoring: Boolean, val reason: ChatBackupException.Reason?) : ChatBackupUiState
}

@HiltViewModel
class ChatBackupViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val backup: ChatBackupUseCase,
    private val privacy: SayLoPrivacy,
    private val biometricsService: BiometricsService,
) : BaseViewModel() {
    private class PendingSave(val password: String, val includeHiddenChats: Boolean)

    val mode: StateFlow<SayLoSessionMode> = privacy.mode

    private val mutableState = MutableStateFlow<ChatBackupUiState>(ChatBackupUiState.Idle)
    val state: StateFlow<ChatBackupUiState> = mutableState.asStateFlow()

    // The app may lock while the system file picker is open, so what was chosen before it waits here.
    private var pendingSave: PendingSave? = null
    private var pendingFile: Uri? = null

    init {
        viewModelScope.launch {
            // The panic PIN must not find a half-finished backup on screen.
            privacy.mode.collect { if (it == SayLoSessionMode.DECOY) reset() }
        }
    }

    /** The file holds the chats and the key they are written to, so an open SayLo is not enough to make one. */
    fun onSaveClick() {
        if (privacy.hasOwnLock()) {
            mutableState.value = ChatBackupUiState.AskPin
        } else {
            viewModelScope.launch {
                biometricsService.performOneTimeAuthentication().onAuthenticated { mutableState.value = ChatBackupUiState.AskNewPassword }
            }
        }
    }

    fun checkPin(pin: String): Boolean {
        val accepted = if (privacy.mode.value == SayLoSessionMode.DECOY) setOf(SayLoPinKind.PANIC) else setOf(SayLoPinKind.MAIN, SayLoPinKind.HIDDEN)
        return privacy.confirmPin(pin, accepted) != null
    }

    fun onPinConfirmed() {
        mutableState.value = ChatBackupUiState.AskNewPassword
    }

    /** @return true when the place for the file should now be chosen. */
    fun onNewPasswordChosen(password: String): Boolean {
        if (privacy.mode.value == SayLoSessionMode.DECOY) {
            mutableState.value = ChatBackupUiState.NothingToSave
            return false
        }
        pendingSave = PendingSave(password, includeHiddenChats = privacy.mode.value == SayLoSessionMode.REVEALED)
        mutableState.value = ChatBackupUiState.Idle
        return true
    }

    fun onSaveLocationChosen(target: Uri?) {
        val save = pendingSave
        pendingSave = null
        if (target == null) return

        mutableState.value = ChatBackupUiState.Working(isRestoring = false)
        viewModelScope.launch {
            var isComplete = false
            try {
                val result = if (save == null) Result.failure(IOException("The app was restarted meanwhile")) else save(target, save)
                isComplete = result.isSuccess
                finish(result.fold({ ChatBackupUiState.Saved(it) }, { failed(isRestoring = false, it) }))
            } finally {
                // Half a backup is worse than none: it looks like a safe copy until the day it is needed.
                if (!isComplete) withContext(NonCancellable + Dispatchers.IO) { deleteFile(target) }
            }
        }
    }

    fun onFileToRestoreChosen(file: Uri?) {
        if (file == null) return
        pendingFile = file
        mutableState.value = ChatBackupUiState.AskFilePassword
    }

    fun onFilePasswordEntered(password: String) {
        val file = pendingFile ?: return
        if (privacy.mode.value == SayLoSessionMode.DECOY) {
            mutableState.value = ChatBackupUiState.Failed(isRestoring = true, ChatBackupException.Reason.WRONG_PASSWORD)
            return
        }

        mutableState.value = ChatBackupUiState.Working(isRestoring = true)
        viewModelScope.launch {
            val result = backup.restore(
                open = { context.contentResolver.openInputStream(file) ?: throw IOException("Cannot open the backup") },
                password = password,
            )
            finish(result.fold({ ChatBackupUiState.Restored(it) }, { failed(isRestoring = true, it) }))
        }
    }

    /** After a wrong password the file is still the right one, so only the password is asked again. */
    fun onRetryPassword() {
        mutableState.value = if (pendingFile == null) ChatBackupUiState.Idle else ChatBackupUiState.AskFilePassword
    }

    fun reset() {
        pendingSave = null
        pendingFile = null
        mutableState.value = ChatBackupUiState.Idle
    }

    private suspend fun save(target: Uri, save: PendingSave): Result<ChatBackupSummary> = withContext(Dispatchers.IO) {
        runCatching { context.contentResolver.openOutputStream(target, "wt") ?: throw IOException("Cannot write the backup") }
            .mapCatching { stream ->
                stream.use { file ->
                    val buffered = file.buffered()
                    backup.export(buffered, save.password, save.includeHiddenChats).getOrThrow()
                    buffered.flush()
                }
            }
            .mapCatching {
                // Read back from where it was stored: a copy nobody checked is not a backup.
                backup.verify(
                    open = { context.contentResolver.openInputStream(target) ?: throw IOException("Cannot read the backup back") },
                    password = save.password,
                ).getOrThrow()
            }
    }

    private fun finish(result: ChatBackupUiState) {
        mutableState.value = if (privacy.mode.value == SayLoSessionMode.DECOY) ChatBackupUiState.Idle else result
    }

    private fun failed(isRestoring: Boolean, error: Throwable): ChatBackupUiState {
        Timber.w(error, "Chat backup failed, restoring: $isRestoring")
        return ChatBackupUiState.Failed(isRestoring, (error as? ChatBackupException)?.reason)
    }

    private fun deleteFile(file: Uri) {
        runCatching { DocumentsContract.deleteDocument(context.contentResolver, file) }
            .onFailure { Timber.w(it, "Could not delete the incomplete backup") }
    }
}
