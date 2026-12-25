package io.paritytech.polkadotapp.feature_chats_impl.presentation.drop

import io.paritytech.polkadotapp.common.domain.privacy.SayLoSessionMode
import io.paritytech.polkadotapp.common.presentation.privacy.rememberSayLoPrivacy
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.paritytech.polkadotapp.common.R as RCommon
import io.paritytech.polkadotapp.common.domain.privacy.SayLoDropPage
import io.paritytech.polkadotapp.common.presentation.privacy.IncognitoKeyboard
import io.paritytech.polkadotapp.design.components.button.default.PolkadotTextButton
import io.paritytech.polkadotapp.design.components.text.NovaText
import io.paritytech.polkadotapp.design.components.text.PolkadotInputField
import io.paritytech.polkadotapp.design.theme.PolkadotTheme
import io.paritytech.polkadotapp.feature_chats_impl.domain.drop.SECRET_DROP_MAX_CHARS
import io.paritytech.polkadotapp.feature_chats_impl.presentation.groups.compose.SayLoFullScreenDialog

/** Shows the secret-drop page requested through [io.paritytech.polkadotapp.common.domain.privacy.SayLoDropEntry], if any. */
@Composable
fun SecretDropHost() {
    val viewModel = hiltViewModel<SecretDropViewModel>()
    val page by viewModel.page.collectAsStateWithLifecycle()
    val currentState by viewModel.state.collectAsStateWithLifecycle()
    val mode by rememberSayLoPrivacy().mode.collectAsStateWithLifecycle()
    // A phrase waiting to be noted down must not surface behind the panic PIN.
    val state = if (mode == SayLoSessionMode.DECOY) currentState.copy(phrase = null) else currentState
    val shownPage = page?.let { if (state.phrase != null) SayLoDropPage.LEAVE else it }

    when (shownPage) {
        null -> Unit
        SayLoDropPage.LEAVE -> DropPage(stringResource(RCommon.string.drop_leave_title), viewModel::onDismiss) {
            LeaveContent(state, viewModel::onLeaveClick, viewModel::onDoneClick)
        }
        SayLoDropPage.PICK_UP -> DropPage(stringResource(RCommon.string.drop_pick_up_title), viewModel::onDismiss) {
            PickUpContent(state, viewModel::onPickUpClick, viewModel::onDoneClick)
        }
    }
}

@Composable
private fun DropPage(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    SayLoFullScreenDialog(title = title, onDismiss = onDismiss) {
        IncognitoKeyboard {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(PolkadotTheme.spacings.large),
                verticalArrangement = Arrangement.spacedBy(PolkadotTheme.spacings.large),
                content = content,
            )
        }
    }
}

@Composable
private fun LeaveContent(state: SecretDropUiState, onLeave: (String) -> Unit, onDone: () -> Unit) {
    var text by remember { mutableStateOf("") }
    val phrase = state.phrase

    if (phrase != null) {
        val context = LocalContext.current
        Explanation(stringResource(RCommon.string.drop_left_description))
        ResultCard(phrase)
        PolkadotTextButton(
            modifier = Modifier.fillMaxWidth(),
            text = stringResource(RCommon.string.common_copy),
            onClick = { context.copySensitive(phrase) },
        )
        PolkadotTextButton(
            modifier = Modifier.fillMaxWidth(),
            text = stringResource(RCommon.string.common_done),
            onClick = onDone,
        )
        return
    }

    Explanation(stringResource(RCommon.string.drop_leave_description))
    DropField(
        value = text,
        onValueChange = { text = it.take(SECRET_DROP_MAX_CHARS) },
        placeholder = stringResource(RCommon.string.drop_leave_placeholder),
        capitalization = KeyboardCapitalization.Sentences,
        enabled = !state.working,
    )
    ErrorText(state)
    PolkadotTextButton(
        modifier = Modifier.fillMaxWidth(),
        text = stringResource(RCommon.string.drop_leave_action),
        enabled = text.isNotBlank(),
        loading = state.working,
        onClick = { onLeave(text) },
    )
}

@Composable
private fun PickUpContent(state: SecretDropUiState, onPickUp: (String) -> Unit, onDone: () -> Unit) {
    var phrase by remember { mutableStateOf("") }
    val pickedUp = state.pickedUpText

    if (pickedUp != null) {
        Explanation(stringResource(RCommon.string.drop_picked_up_description))
        ResultCard(pickedUp)
        PolkadotTextButton(
            modifier = Modifier.fillMaxWidth(),
            text = stringResource(RCommon.string.common_done),
            onClick = onDone,
        )
        return
    }

    Explanation(stringResource(RCommon.string.drop_pick_up_description))
    DropField(
        value = phrase,
        onValueChange = { phrase = it },
        placeholder = stringResource(RCommon.string.drop_pick_up_placeholder),
        capitalization = KeyboardCapitalization.None,
        enabled = !state.working,
    )
    ErrorText(state)
    PolkadotTextButton(
        modifier = Modifier.fillMaxWidth(),
        text = stringResource(RCommon.string.drop_pick_up_action),
        enabled = phrase.isNotBlank(),
        loading = state.working,
        onClick = { onPickUp(phrase) },
    )
}

@Composable
private fun Explanation(text: String) {
    NovaText(
        text = text,
        style = PolkadotTheme.typography.body.medium,
        color = PolkadotTheme.colors.fg.secondary,
    )
}

@Composable
private fun ErrorText(state: SecretDropUiState) {
    val error = state.error ?: return
    NovaText(
        text = stringResource(error),
        style = PolkadotTheme.typography.body.medium,
        color = PolkadotTheme.colors.fg.error,
    )
}

@Composable
private fun ResultCard(text: String) {
    NovaText(
        modifier = Modifier
            .fillMaxWidth()
            .clip(PolkadotTheme.shapes.large)
            .background(PolkadotTheme.colors.bg.surface.container)
            .padding(PolkadotTheme.spacings.large),
        text = text,
        style = PolkadotTheme.typography.title.medium,
        color = PolkadotTheme.colors.fg.primary,
    )
}

@Composable
private fun DropField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    capitalization: KeyboardCapitalization,
    enabled: Boolean,
) {
    PolkadotInputField(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 120.dp)
            .clip(PolkadotTheme.shapes.large)
            .background(PolkadotTheme.colors.bg.surface.container)
            .padding(PolkadotTheme.spacings.large),
        value = value,
        onValueChange = onValueChange,
        enabled = enabled,
        singleLine = false,
        keyboardOptions = KeyboardOptions(capitalization = capitalization, autoCorrectEnabled = false),
        placeholder = { NovaText(text = placeholder, color = PolkadotTheme.colors.fg.tertiary) },
    )
}

// Keeps the words out of the clipboard preview and of clipboard history that honours the flag.
private fun Context.copySensitive(text: String) {
    val clip = ClipData.newPlainText("SayLo", text)
    clip.description.extras = PersistableBundle().apply {
        putBoolean(EXTRA_IS_SENSITIVE, true)
    }
    getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
}

// ClipDescription.EXTRA_IS_SENSITIVE, a constant only from API 33 on.
private const val EXTRA_IS_SENSITIVE = "android.content.extra.IS_SENSITIVE"
