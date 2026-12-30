package io.paritytech.polkadotapp.common.presentation.privacy

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.seconds
import io.paritytech.polkadotapp.common.R as RCommon

/** "Try again in 0:30" while PINs are refused, null otherwise. Looks again after every wrong PIN ([errorCount]). */
@Composable
fun rememberPinWaitText(errorCount: Int): String? {
    val privacy = rememberSayLoPrivacy()
    var secondsLeft by remember { mutableLongStateOf(privacy.pinWaitMillis().toSecondsLeft()) }

    LaunchedEffect(errorCount) {
        do {
            secondsLeft = privacy.pinWaitMillis().toSecondsLeft()
            delay(1.seconds)
        } while (secondsLeft > 0)
    }

    return if (secondsLeft > 0) {
        stringResource(RCommon.string.privacy_pin_wait, "%d:%02d".format(secondsLeft / 60, secondsLeft % 60))
    } else {
        null
    }
}

private fun Long.toSecondsLeft() = (this + 999) / 1000
