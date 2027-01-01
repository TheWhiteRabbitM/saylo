package io.paritytech.polkadotapp.feature_settings_impl.presentation.connectedApps

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.paritytech.polkadotapp.common.presentation.privacy.SayLoProtectedWindow
import io.paritytech.polkadotapp.design.components.icon.NovaIcons
import io.paritytech.polkadotapp.design.components.icon.vectors.GridOutlined
import io.paritytech.polkadotapp.design.components.menu.PolkadotMenuList
import io.paritytech.polkadotapp.design.components.spacer.VerticalSpacer
import io.paritytech.polkadotapp.design.components.text.NovaText
import io.paritytech.polkadotapp.design.theme.PolkadotTheme
import io.paritytech.polkadotapp.feature_app_connect_api.domain.AppPermission
import io.paritytech.polkadotapp.feature_app_connect_api.domain.ConnectedApp
import io.paritytech.polkadotapp.feature_settings_impl.presentation.common.SettingsMenuItem
import io.paritytech.polkadotapp.common.R as RCommon

/** The apps let in with "Sign in with SayLo". Takes no room until there is one. */
@Composable
internal fun ConnectedAppsSection() {
    // Previews have no Hilt application to take the view model from.
    if (!LocalInspectionMode.current) {
        val viewModel = hiltViewModel<ConnectedAppsViewModel>()
        val apps by viewModel.apps.collectAsStateWithLifecycle()
        var selected by remember { mutableStateOf<ConnectedApp?>(null) }

        if (apps.isNotEmpty()) {
            Column {
                PolkadotMenuList(headerText = stringResource(RCommon.string.app_connect_section)) {
                    apps.forEach { app ->
                        SettingsMenuItem(icon = NovaIcons.GridOutlined, title = app.label, onClick = { selected = app })
                    }
                }
                VerticalSpacer { large }
            }
        }

        selected?.let { app ->
            DisconnectDialog(
                app = app,
                onConfirm = {
                    viewModel.disconnect(app)
                    selected = null
                },
                onDismiss = { selected = null },
            )
        }
    }
}

@Composable
private fun DisconnectDialog(app: ConnectedApp, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PolkadotTheme.colors.bg.surface.container,
        title = {
            SayLoProtectedWindow(onLocked = onDismiss)
            NovaText(
                text = stringResource(RCommon.string.app_connect_disconnect_title, app.label),
                style = PolkadotTheme.typography.title.small,
                color = PolkadotTheme.colors.fg.primary,
            )
        },
        text = {
            NovaText(
                text = listOfNotNull(
                    stringResource(RCommon.string.app_connect_disconnect_posts).takeIf { AppPermission.PUBLIC_FEED in app.permissions },
                    stringResource(RCommon.string.app_connect_disconnect_fees).takeIf { AppPermission.NETWORK_FEES in app.permissions },
                    stringResource(RCommon.string.app_connect_disconnect_text, app.packageName),
                ).joinToString("\n\n"),
                style = PolkadotTheme.typography.body.medium,
                color = PolkadotTheme.colors.fg.secondary,
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                NovaText(text = stringResource(RCommon.string.app_connect_disconnect), color = PolkadotTheme.colors.fg.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                NovaText(text = stringResource(RCommon.string.common_cancel), color = PolkadotTheme.colors.fg.link)
            }
        },
    )
}
