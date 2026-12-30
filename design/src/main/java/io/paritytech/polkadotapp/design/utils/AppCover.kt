package io.paritytech.polkadotapp.design.utils

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** SayLo: true while the lock screen covers the app. Pop-ups and sheets are windows of their own, above it, so they must go. */
object AppCover {
    var isCovered: Boolean by mutableStateOf(false)
}
