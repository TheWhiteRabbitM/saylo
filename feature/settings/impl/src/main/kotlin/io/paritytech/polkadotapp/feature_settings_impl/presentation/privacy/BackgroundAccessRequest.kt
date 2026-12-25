package io.paritytech.polkadotapp.feature_settings_impl.presentation.privacy

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import timber.log.Timber

/** Asks to show notifications, then to keep running while the phone sleeps. Refusing either one is fine. */
@Composable
internal fun rememberBackgroundAccessRequest(): () -> Unit {
    val context = LocalContext.current
    val notificationsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        context.requestIgnoreBatteryOptimizations()
    }

    return {
        if (context.needsNotificationPermission()) {
            notificationsLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            context.requestIgnoreBatteryOptimizations()
        }
    }
}

private fun Context.needsNotificationPermission(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED

@SuppressLint("BatteryLife")
private fun Context.requestIgnoreBatteryOptimizations() {
    if (getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)) return

    runCatching {
        startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
    }.onFailure { Timber.w(it, "Could not ask to ignore battery optimizations") }
}
