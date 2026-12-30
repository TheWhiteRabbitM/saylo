package io.paritytech.polkadotapp.app.root.presentation.root.compose

import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.rememberCoroutineScope
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.paritytech.polkadotapp.common.R as RCommon
import io.paritytech.polkadotapp.common.presentation.privacy.PinDots
import io.paritytech.polkadotapp.common.presentation.privacy.PinKeypad
import io.paritytech.polkadotapp.common.presentation.privacy.SAYLO_PIN_LENGTH
import io.paritytech.polkadotapp.common.presentation.privacy.rememberPinWaitText
import io.paritytech.polkadotapp.design.components.brand.SayLoLogo
import io.paritytech.polkadotapp.design.components.icon.NovaIcons
import io.paritytech.polkadotapp.design.components.icon.vectors.ArrowLeft
import io.paritytech.polkadotapp.design.components.icon.vectors.Fingerprint
import io.paritytech.polkadotapp.design.components.spacer.VerticalSpacer
import io.paritytech.polkadotapp.design.components.surface.PolkadotSurface
import io.paritytech.polkadotapp.design.components.text.NovaText
import io.paritytech.polkadotapp.design.theme.PolkadotTheme

/** Full-screen lock above every other window of the activity; it consumes touches and back presses. */
@Composable
fun SayLoLockOverlay(
    locked: Boolean,
    biometricAvailable: Boolean,
    onPinEntered: (String) -> Boolean,
    onBiometricClick: () -> Unit,
    onBack: () -> Unit = {},
) {
    AnimatedVisibility(
        visible = locked,
        enter = EnterTransition.None,
        exit = fadeOut() + scaleOut(targetScale = 1.08f),
    ) {
        var pin by remember { mutableStateOf("") }
        var errors by remember { mutableIntStateOf(0) }
        var checking by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        val waitText = rememberPinWaitText(errors)

        LaunchedEffect(Unit) { if (biometricAvailable) onBiometricClick() }
        BackHandler(enabled = true, onBack = onBack)

        PolkadotSurface(
            modifier = Modifier
                .fillMaxSize()
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { },
            color = PolkadotTheme.colors.bg.surface.main,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(PolkadotTheme.spacings.large),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                SayLoLogo(modifier = Modifier, markHeight = 36.dp)
                VerticalSpacer { extraLarge }
                NovaText(
                    text = waitText ?: stringResource(RCommon.string.privacy_lock_title),
                    style = PolkadotTheme.typography.title.medium,
                    color = PolkadotTheme.colors.fg.primary,
                    textAlign = TextAlign.Center,
                )
                VerticalSpacer { large }
                PinDots(modifier = Modifier, length = pin.length, errorCount = errors)
                VerticalSpacer { extraLarge }
                PinKeypad(
                    modifier = Modifier,
                    onDigit = { digit ->
                        if (!checking && waitText == null && pin.length < SAYLO_PIN_LENGTH) pin += digit
                        if (!checking && pin.length == SAYLO_PIN_LENGTH) {
                            val entered = pin
                            checking = true
                            // The PIN check is a slow key derivation: off the main thread so the pad never freezes.
                            scope.launch {
                                val ok = withContext(Dispatchers.Default) { onPinEntered(entered) }
                                if (!ok) errors++
                                pin = ""
                                checking = false
                            }
                        }
                    },
                    onDelete = { pin = pin.dropLast(1) },
                    deleteIcon = NovaIcons.ArrowLeft,
                    deleteDescription = stringResource(RCommon.string.privacy_pin_delete),
                    extraKey = if (biometricAvailable) {
                        {
                            Icon(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clickable(onClick = onBiometricClick),
                                imageVector = NovaIcons.Fingerprint,
                                contentDescription = stringResource(RCommon.string.privacy_unlock_biometric),
                                tint = PolkadotTheme.colors.fg.link,
                            )
                        }
                    } else {
                        null
                    },
                )
            }
        }
    }
}
