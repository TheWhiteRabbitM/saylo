package io.paritytech.polkadotapp.feature_app_connect_impl.presentation

import kotlinx.coroutines.delay
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import io.paritytech.polkadotapp.design.components.button.common.PolkadotButtonStyle
import io.paritytech.polkadotapp.design.components.button.default.PolkadotTextButton
import io.paritytech.polkadotapp.design.components.spacer.VerticalSpacer
import io.paritytech.polkadotapp.design.components.surface.PolkadotSurface
import io.paritytech.polkadotapp.design.components.text.NovaText
import io.paritytech.polkadotapp.design.theme.PolkadotTheme
import io.paritytech.polkadotapp.feature_app_connect_api.domain.AppPermission
import io.paritytech.polkadotapp.feature_app_connect_impl.domain.ConnectRequest
import io.paritytech.polkadotapp.feature_app_connect_impl.domain.DailyFeeClaims
import io.paritytech.polkadotapp.common.R as RCommon

private const val ICON_PIXELS = 192

/** The question may appear right under a finger that was tapping in the other app. */
private const val ALLOW_DELAY_MILLIS = 1000L

@Composable
fun AppConnectScreen(
    request: ConnectRequest?,
    onAllow: () -> Unit,
    onDeny: () -> Unit,
) {
    var canAllow by remember { mutableStateOf(false) }
    LaunchedEffect(request) {
        canAllow = false
        delay(ALLOW_DELAY_MILLIS)
        canAllow = true
    }

    PolkadotSurface(modifier = Modifier.fillMaxSize(), color = PolkadotTheme.colors.bg.surface.main) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(PolkadotTheme.spacings.large),
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                when (request) {
                    is ConnectRequest.Ready -> Question(request)
                    ConnectRequest.NoAccount -> Title(stringResource(RCommon.string.app_connect_no_account))
                    ConnectRequest.UnknownCaller -> Title(stringResource(RCommon.string.app_connect_unknown_app))
                    null -> Unit
                }
            }

            if (request is ConnectRequest.Ready) {
                PolkadotTextButton(
                    modifier = Modifier.fillMaxWidth(),
                    text = stringResource(RCommon.string.app_connect_allow),
                    enabled = canAllow,
                    onClick = onAllow,
                )
                VerticalSpacer { small }
            }
            if (request != null) {
                PolkadotTextButton(
                    modifier = Modifier.fillMaxWidth(),
                    text = stringResource(if (request is ConnectRequest.Ready) RCommon.string.app_connect_deny else RCommon.string.app_connect_close),
                    style = PolkadotButtonStyle.secondary(),
                    onClick = onDeny,
                )
            }
        }
    }
}

@Composable
private fun Question(request: ConnectRequest.Ready) {
    val packageManager = LocalContext.current.packageManager
    val icon = remember(request.caller.packageName) {
        runCatching { packageManager.getApplicationIcon(request.caller.packageName).toBitmap(ICON_PIXELS, ICON_PIXELS).asImageBitmap() }.getOrNull()
    }

    if (icon != null) {
        Image(modifier = Modifier.size(72.dp), bitmap = icon, contentDescription = null)
        VerticalSpacer { large }
    }
    Title(stringResource(RCommon.string.app_connect_title, request.caller.label))
    VerticalSpacer { small }
    Body(request.caller.packageName)
    VerticalSpacer { extraLarge }
    Body(stringResource(RCommon.string.app_connect_will_know, request.identity.username))
    VerticalSpacer { medium }
    if (AppPermission.NETWORK_FEES in request.permissions) {
        Body(stringResource(RCommon.string.app_connect_will_get_fees, DailyFeeClaims.MAX_PER_APP), color = PolkadotTheme.colors.fg.primary)
        VerticalSpacer { medium }
    }
    if (AppPermission.PUBLIC_FEED in request.permissions) {
        Body(stringResource(RCommon.string.app_connect_will_publish), color = PolkadotTheme.colors.fg.primary)
        VerticalSpacer { medium }
        Body(stringResource(RCommon.string.app_connect_cannot_publishing))
    } else {
        Body(stringResource(RCommon.string.app_connect_cannot))
    }
    VerticalSpacer { medium }
    Body(stringResource(RCommon.string.app_connect_warning))
}

@Composable
private fun Title(text: String) {
    NovaText(
        text = text,
        style = PolkadotTheme.typography.title.medium,
        color = PolkadotTheme.colors.fg.primary,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun Body(text: String, color: Color = PolkadotTheme.colors.fg.secondary) {
    NovaText(
        text = text,
        style = PolkadotTheme.typography.body.medium,
        color = color,
        textAlign = TextAlign.Center,
    )
}
