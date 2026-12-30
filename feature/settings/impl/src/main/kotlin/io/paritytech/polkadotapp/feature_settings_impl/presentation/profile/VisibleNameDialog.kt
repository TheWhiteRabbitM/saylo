package io.paritytech.polkadotapp.feature_settings_impl.presentation.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import io.paritytech.polkadotapp.common.R as RCommon
import io.paritytech.polkadotapp.common.presentation.privacy.SayLoProtectedWindow
import io.paritytech.polkadotapp.design.components.text.NovaText
import io.paritytech.polkadotapp.design.components.text.PolkadotInputField
import io.paritytech.polkadotapp.design.theme.PolkadotTheme
import io.paritytech.polkadotapp.feature_chats_api.domain.profile.SAYLO_NICKNAME_MAX_LENGTH

@Composable
fun VisibleNameDialog(
    current: String?,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var value by rememberSaveable { mutableStateOf(current.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PolkadotTheme.colors.bg.surface.container,
        title = { NovaText(text = stringResource(RCommon.string.settings_visible_name)) },
        text = {
            SayLoProtectedWindow(onLocked = onDismiss)
            Column(verticalArrangement = Arrangement.spacedBy(PolkadotTheme.spacings.extraMedium)) {
                NovaText(
                    text = stringResource(RCommon.string.settings_visible_name_description),
                    style = PolkadotTheme.typography.body.medium,
                    color = PolkadotTheme.colors.fg.secondary,
                )
                PolkadotInputField(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(PolkadotTheme.shapes.full)
                        .background(PolkadotTheme.colors.bg.surface.main)
                        .padding(horizontal = PolkadotTheme.spacings.mediumIncreased, vertical = PolkadotTheme.spacings.extraMedium),
                    value = value,
                    onValueChange = { value = it.take(SAYLO_NICKNAME_MAX_LENGTH) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    placeholder = {
                        NovaText(
                            text = stringResource(RCommon.string.settings_visible_name_placeholder),
                            color = PolkadotTheme.colors.fg.tertiary,
                        )
                    },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(value)
                onDismiss()
            }) { NovaText(text = stringResource(RCommon.string.common_save), color = PolkadotTheme.colors.fg.link) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { NovaText(text = stringResource(RCommon.string.common_cancel)) }
        },
    )
}
