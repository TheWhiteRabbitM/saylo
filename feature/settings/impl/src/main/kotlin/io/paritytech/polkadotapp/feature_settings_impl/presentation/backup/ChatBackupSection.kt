package io.paritytech.polkadotapp.feature_settings_impl.presentation.backup

import io.paritytech.polkadotapp.feature_settings_api.presentation.privacy.PinCheckDialog
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.paritytech.polkadotapp.common.R as RCommon
import io.paritytech.polkadotapp.common.domain.privacy.SayLoSessionMode
import io.paritytech.polkadotapp.common.presentation.privacy.SayLoProtectedWindow
import io.paritytech.polkadotapp.design.components.icon.NovaIcons
import io.paritytech.polkadotapp.design.components.icon.vectors.Download
import io.paritytech.polkadotapp.design.components.icon.vectors.Upload
import io.paritytech.polkadotapp.design.components.menu.PolkadotMenuList
import io.paritytech.polkadotapp.design.components.text.NovaText
import io.paritytech.polkadotapp.design.components.text.PolkadotInputField
import io.paritytech.polkadotapp.design.theme.PolkadotTheme
import io.paritytech.polkadotapp.feature_device_sync_api.domain.backup.CHAT_BACKUP_MIN_PASSWORD_LENGTH
import io.paritytech.polkadotapp.feature_device_sync_api.domain.backup.ChatBackupException.Reason
import io.paritytech.polkadotapp.feature_settings_impl.presentation.common.SettingsMenuItem
import java.time.LocalDate

private const val BACKUP_MIME_TYPE = "application/octet-stream"

/** Saves the chats to a password-protected file and brings them back. */
@Composable
internal fun ChatBackupSection() {
    // Previews have no Hilt application to take the view model from.
    if (LocalInspectionMode.current) {
        ChatBackupMenu(onSave = {}, onRestore = {})
        return
    }

    val viewModel: ChatBackupViewModel = hiltViewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val mode by viewModel.mode.collectAsStateWithLifecycle()
    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(BACKUP_MIME_TYPE), viewModel::onSaveLocationChosen)
    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument(), viewModel::onFileToRestoreChosen)

    ChatBackupMenu(
        onSave = viewModel::onSaveClick,
        // Some file apps give unknown extensions a type of their own, so nothing is filtered out.
        onRestore = { openLauncher.launch(arrayOf("*/*")) },
    )

    // Dialogs would show above the lock screen; they come back once it is open again.
    if (mode == SayLoSessionMode.LOCKED) return

    when (val current = state) {
        ChatBackupUiState.Idle -> Unit

        ChatBackupUiState.AskPin -> PinCheckDialog(
            title = stringResource(RCommon.string.chat_backup_save),
            description = stringResource(RCommon.string.privacy_pin_check_description),
            checkPin = viewModel::checkPin,
            onConfirmed = viewModel::onPinConfirmed,
            onDismiss = viewModel::reset,
        )

        ChatBackupUiState.AskNewPassword -> NewPasswordDialog(
            onConfirm = { password ->
                if (viewModel.onNewPasswordChosen(password)) saveLauncher.launch("SayLo-backup-${LocalDate.now()}.saylo")
            },
            onDismiss = viewModel::reset,
        )

        ChatBackupUiState.AskFilePassword -> FilePasswordDialog(
            onConfirm = viewModel::onFilePasswordEntered,
            onDismiss = viewModel::reset,
        )

        is ChatBackupUiState.Working -> WorkingDialog(current.isRestoring)

        is ChatBackupUiState.Failed -> MessageDialog(
            title = stringResource(if (current.isRestoring) RCommon.string.chat_backup_restore_failed else RCommon.string.chat_backup_save_failed),
            text = failureText(current),
            onDismiss = if (current.reason == Reason.WRONG_PASSWORD) viewModel::onRetryPassword else viewModel::reset,
        )

        is ChatBackupUiState.Saved -> MessageDialog(
            title = stringResource(RCommon.string.chat_backup_saved_title),
            text = stringResource(RCommon.string.chat_backup_saved_text, current.summary.contacts, current.summary.messages),
            onDismiss = viewModel::reset,
        )

        is ChatBackupUiState.Restored -> MessageDialog(
            title = stringResource(RCommon.string.chat_backup_restored_title),
            text = buildString {
                append(stringResource(RCommon.string.chat_backup_restored_text, current.summary.contacts, current.summary.messages))
                if (current.summary.reconnectNeeded) append("\n\n").append(stringResource(RCommon.string.chat_backup_reconnect))
            },
            onDismiss = viewModel::reset,
        )

        ChatBackupUiState.NothingToSave -> MessageDialog(
            title = stringResource(RCommon.string.chat_backup_save),
            text = stringResource(RCommon.string.chat_backup_nothing),
            onDismiss = viewModel::reset,
        )
    }
}

@Composable
private fun ChatBackupMenu(onSave: () -> Unit, onRestore: () -> Unit) {
    PolkadotMenuList(headerText = stringResource(RCommon.string.chat_backup_section)) {
        SettingsMenuItem(icon = NovaIcons.Upload, title = stringResource(RCommon.string.chat_backup_save), onClick = onSave)
        SettingsMenuItem(icon = NovaIcons.Download, title = stringResource(RCommon.string.chat_backup_restore), onClick = onRestore)
    }
}

@Composable
private fun failureText(failure: ChatBackupUiState.Failed): String = stringResource(
    when (failure.reason) {
        Reason.NOT_A_BACKUP -> RCommon.string.chat_backup_error_not_backup
        Reason.NEWER_VERSION -> RCommon.string.chat_backup_error_newer
        Reason.WRONG_PASSWORD -> RCommon.string.chat_backup_error_password
        Reason.DAMAGED -> RCommon.string.chat_backup_error_damaged
        Reason.OTHER_ACCOUNT -> RCommon.string.chat_backup_error_account
        Reason.CONTACTS_UNAVAILABLE -> RCommon.string.chat_backup_error_network
        null -> if (failure.isRestoring) RCommon.string.chat_backup_error_read else RCommon.string.chat_backup_error_write
    }
)

@Composable
private fun NewPasswordDialog(onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    // Plain remember on purpose: a password must not end up in the saved instance state.
    var password by remember { mutableStateOf("") }
    var repeated by remember { mutableStateOf("") }
    val isLongEnough = password.length >= CHAT_BACKUP_MIN_PASSWORD_LENGTH

    BackupDialog(
        title = stringResource(RCommon.string.chat_backup_save),
        confirmText = stringResource(RCommon.string.common_continue),
        isConfirmEnabled = isLongEnough && password == repeated,
        onConfirm = { onConfirm(password) },
        onDismiss = onDismiss,
    ) {
        DialogText(stringResource(RCommon.string.chat_backup_save_text, CHAT_BACKUP_MIN_PASSWORD_LENGTH))
        DialogText(stringResource(RCommon.string.chat_backup_hidden_note))
        PasswordField(password, stringResource(RCommon.string.chat_backup_password)) { password = it }
        PasswordField(repeated, stringResource(RCommon.string.chat_backup_password_repeat)) { repeated = it }
        if (isLongEnough && repeated.length >= password.length && repeated != password) {
            DialogText(stringResource(RCommon.string.chat_backup_password_mismatch))
        }
    }
}

@Composable
private fun FilePasswordDialog(onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var password by remember { mutableStateOf("") }

    BackupDialog(
        title = stringResource(RCommon.string.chat_backup_restore),
        confirmText = stringResource(RCommon.string.common_continue),
        isConfirmEnabled = password.isNotEmpty(),
        onConfirm = { onConfirm(password) },
        onDismiss = onDismiss,
    ) {
        DialogText(stringResource(RCommon.string.chat_backup_restore_text))
        PasswordField(password, stringResource(RCommon.string.chat_backup_password)) { password = it }
    }
}

@Composable
private fun WorkingDialog(isRestoring: Boolean) {
    AlertDialog(
        onDismissRequest = {},
        containerColor = PolkadotTheme.colors.bg.surface.container,
        title = {
            NovaText(stringResource(if (isRestoring) RCommon.string.chat_backup_restoring else RCommon.string.chat_backup_saving))
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(PolkadotTheme.spacings.extraMedium)) {
                DialogText(stringResource(RCommon.string.chat_backup_keep_open))
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {},
    )
}

@Composable
private fun MessageDialog(title: String, text: String, onDismiss: () -> Unit) {
    BackupDialog(
        title = title,
        confirmText = stringResource(RCommon.string.common_ok),
        isConfirmEnabled = true,
        onConfirm = onDismiss,
        onDismiss = onDismiss,
        isCancelShown = false,
    ) { DialogText(text) }
}

@Composable
private fun BackupDialog(
    title: String,
    confirmText: String,
    isConfirmEnabled: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    isCancelShown: Boolean = true,
    content: @Composable () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PolkadotTheme.colors.bg.surface.container,
        title = { NovaText(text = title) },
        text = {
            SayLoProtectedWindow(onLocked = {})
            Column(verticalArrangement = Arrangement.spacedBy(PolkadotTheme.spacings.extraMedium)) { content() }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = isConfirmEnabled) {
                NovaText(
                    text = confirmText,
                    color = if (isConfirmEnabled) PolkadotTheme.colors.fg.link else PolkadotTheme.colors.fg.tertiary,
                )
            }
        },
        dismissButton = {
            if (isCancelShown) TextButton(onClick = onDismiss) { NovaText(text = stringResource(RCommon.string.common_cancel)) }
        },
    )
}

@Composable
private fun DialogText(text: String) {
    NovaText(text = text, style = PolkadotTheme.typography.body.medium, color = PolkadotTheme.colors.fg.secondary)
}

@Composable
private fun PasswordField(value: String, placeholder: String, onValueChange: (String) -> Unit) {
    PolkadotInputField(
        modifier = Modifier
            .fillMaxWidth()
            .clip(PolkadotTheme.shapes.full)
            .background(PolkadotTheme.colors.bg.surface.main)
            .padding(horizontal = PolkadotTheme.spacings.mediumIncreased, vertical = PolkadotTheme.spacings.extraMedium),
        value = value,
        onValueChange = onValueChange,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
        placeholder = { NovaText(text = placeholder, color = PolkadotTheme.colors.fg.tertiary) },
    )
}
