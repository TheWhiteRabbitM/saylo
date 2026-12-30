package io.paritytech.polkadotapp.feature_settings_impl.presentation.privacy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.paritytech.polkadotapp.common.presentation.privacy.PinDots
import io.paritytech.polkadotapp.common.presentation.privacy.PinKeypad
import io.paritytech.polkadotapp.common.presentation.privacy.SAYLO_PIN_LENGTH
import io.paritytech.polkadotapp.common.presentation.privacy.SayLoProtectedWindow
import io.paritytech.polkadotapp.common.presentation.privacy.rememberPinWaitText
import io.paritytech.polkadotapp.design.components.icon.NovaIcons
import io.paritytech.polkadotapp.design.components.icon.vectors.ArrowLeft
import io.paritytech.polkadotapp.design.components.spacer.VerticalSpacer
import io.paritytech.polkadotapp.design.components.surface.PolkadotSurface
import io.paritytech.polkadotapp.design.components.text.NovaText
import io.paritytech.polkadotapp.design.theme.PolkadotTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import io.paritytech.polkadotapp.common.R as RCommon

/** Asks for a PIN that already exists. [checkPin] runs off the main thread: the check is slow on purpose. */
@Composable
internal fun PinCheckDialog(
    title: String,
    description: String,
    checkPin: (String) -> Boolean,
    onConfirmed: () -> Unit,
    onDismiss: () -> Unit,
) {
    var pin by remember { mutableStateOf("") }
    var errors by remember { mutableIntStateOf(0) }
    var checking by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        SayLoProtectedWindow(onLocked = onDismiss)
        val waitText = rememberPinWaitText(errors)
        val problem = waitText ?: if (errors > 0) stringResource(RCommon.string.privacy_pin_wrong) else null

        PolkadotSurface(modifier = Modifier.fillMaxSize(), color = PolkadotTheme.colors.bg.surface.main) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(PolkadotTheme.spacings.large),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                NovaText(
                    text = title,
                    style = PolkadotTheme.typography.title.medium,
                    color = PolkadotTheme.colors.fg.primary,
                    textAlign = TextAlign.Center,
                )
                VerticalSpacer { small }
                NovaText(
                    text = problem ?: description,
                    style = PolkadotTheme.typography.body.medium,
                    color = if (problem != null) PolkadotTheme.colors.fg.error else PolkadotTheme.colors.fg.secondary,
                    textAlign = TextAlign.Center,
                )
                VerticalSpacer { extraLarge }
                PinDots(modifier = Modifier, length = pin.length, errorCount = errors)
                VerticalSpacer { extraLarge }
                PinKeypad(
                    modifier = Modifier,
                    onDigit = { digit ->
                        if (!checking && waitText == null && pin.length < SAYLO_PIN_LENGTH) pin += digit
                        if (!checking && pin.length == SAYLO_PIN_LENGTH) {
                            val entered = pin
                            checking = true
                            scope.launch {
                                val isRight = withContext(Dispatchers.Default) { checkPin(entered) }
                                pin = ""
                                checking = false
                                if (isRight) onConfirmed() else errors++
                            }
                        }
                    },
                    onDelete = { pin = pin.dropLast(1) },
                    deleteIcon = NovaIcons.ArrowLeft,
                    deleteDescription = stringResource(RCommon.string.privacy_pin_delete),
                )
                VerticalSpacer { large }
                TextButton(onClick = onDismiss) {
                    NovaText(text = stringResource(RCommon.string.common_cancel), color = PolkadotTheme.colors.fg.link)
                }
            }
        }
    }
}
