package io.paritytech.polkadotapp.common.presentation.privacy

import android.content.Context
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.paritytech.polkadotapp.common.domain.privacy.SayLoSessionMode

/**
 * Dialogs and bottom sheets live in their own windows: the activity's lock overlay and FLAG_SECURE do not reach them.
 * Placed inside one, this closes it when the app locks and keeps it out of screenshots while the screen shield is on.
 */
@Composable
fun SayLoProtectedWindow(onLocked: () -> Unit) {
    val privacy = rememberSayLoPrivacy()
    val mode by privacy.mode.collectAsStateWithLifecycle()
    val settings by privacy.settings.collectAsStateWithLifecycle()
    val currentOnLocked by rememberUpdatedState(onLocked)

    LaunchedEffect(mode) {
        if (mode == SayLoSessionMode.LOCKED) currentOnLocked()
    }

    val view = LocalView.current
    DisposableEffect(view, settings.screenShield) {
        val root = view.rootView
        val params = root.layoutParams as? WindowManager.LayoutParams
        val windowManager = view.context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        if (params != null && windowManager != null && root.isAttachedToWindow) {
            params.flags = if (settings.screenShield) {
                params.flags or WindowManager.LayoutParams.FLAG_SECURE
            } else {
                params.flags and WindowManager.LayoutParams.FLAG_SECURE.inv()
            }
            runCatching { windowManager.updateViewLayout(root, params) }
        }
        onDispose { }
    }
}
