package io.paritytech.polkadotapp.feature_chats_impl.data.connection

import android.app.AlarmManager
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.AndroidEntryPoint
import io.paritytech.polkadotapp.common.domain.privacy.SayLoPrivacy
import io.paritytech.polkadotapp.common.presentation.ActivityIntentProvider
import io.paritytech.polkadotapp.common.utils.runCancellableCatching
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import javax.inject.Inject
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import io.paritytech.polkadotapp.common.R as RCommon

/** "Instant notifications": keeps the chats connected while the app is closed, without any push server. */
@AndroidEntryPoint
class SayLoConnectionService : Service() {
    @Inject
    lateinit var privacy: SayLoPrivacy

    @Inject
    lateinit var liveConnection: SayLoLiveConnection

    @Inject
    lateinit var intentProvider: ActivityIntentProvider

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var holdJob: Job? = null

    private val alarmManager by lazy { getSystemService(AlarmManager::class.java) }

    private val refreshIntent by lazy {
        PendingIntent.getForegroundService(
            this,
            0,
            Intent(this, SayLoConnectionService::class.java).setAction(ACTION_REFRESH),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val promoted = runCatching { promoteToForeground() }
            .onFailure { Timber.w(it, "sayloConnection: could not run in the foreground") }
            .isSuccess

        if (!promoted || !privacy.settings.value.instantNotifications) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (intent?.action == ACTION_REFRESH) refresh()
        scheduleRefresh()
        holdConnection()

        return START_STICKY
    }

    override fun onDestroy() {
        isRunning = false
        alarmManager.cancel(refreshIntent)
        scope.cancel()
        super.onDestroy()
    }

    private fun holdConnection() {
        if (holdJob != null) return
        isRunning = true

        holdJob = scope.launch {
            while (isActive) {
                runCancellableCatching { liveConnection.hold() }
                    .onFailure { Timber.w(it, "sayloConnection: connection dropped, retrying") }
                delay(RETRY_DELAY)
            }
        }

        // Stopping from the inside, never with stopService: a service stopped before it reached the
        // foreground takes the whole app down.
        scope.launch {
            privacy.settings.first { !it.instantNotifications }
            stopSelf()
        }
    }

    private fun refresh() {
        val wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG)
        wakeLock.acquire(REFRESH_LIMIT.inWholeMilliseconds)

        // Only as long as it takes: usually the node answers at once and the phone goes back to sleep.
        scope.launch {
            withTimeoutOrNull(REFRESH_LIMIT) {
                liveConnection.ensureAlive()
                delay(CATCH_UP_TIME)
            }
        }.invokeOnCompletion { if (wakeLock.isHeld) wakeLock.release() }
    }

    private fun scheduleRefresh() {
        val nextRefresh = SystemClock.elapsedRealtime() + REFRESH_INTERVAL.inWholeMilliseconds

        // Only an exact alarm may bring the service back after Android stopped it.
        if (canUseExactAlarms()) {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, nextRefresh, refreshIntent)
        } else {
            alarmManager.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, nextRefresh, refreshIntent)
        }
    }

    private fun canUseExactAlarms(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()

    private fun promoteToForeground() {
        ServiceCompat.startForeground(this, NOTIFICATION_ID, createNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
    }

    private fun createNotification(): Notification {
        NotificationManagerCompat.from(this).createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_LOW)
                .setName(getString(RCommon.string.privacy_instant_notifications))
                .setShowBadge(false)
                .build()
        )

        val canStayAwake = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
        val message = if (canStayAwake) RCommon.string.instant_notifications_active_message else RCommon.string.instant_notifications_limited_message
        val onTap = if (canStayAwake) intentProvider.getRootIntent() else Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        val tapIntent = PendingIntent.getActivity(this, 0, onTap, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(RCommon.drawable.ic_notification_default)
            .setContentTitle(getString(RCommon.string.instant_notifications_active_title))
            .setContentText(getString(message))
            .setContentIntent(tapIntent)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setOngoing(true)
            .setShowWhen(false)
            .build()
    }

    companion object {
        private const val ACTION_REFRESH = "io.paritytech.polkadotapp.action.SAYLO_REFRESH_CONNECTION"
        private const val CHANNEL_ID = "saylo_live_connection"
        private const val WAKE_LOCK_TAG = "SayLo:connectionRefresh"
        private const val NOTIFICATION_ID = 7201

        // Short enough for home routers and most mobile networks to keep an idle connection open.
        private val REFRESH_INTERVAL = 10.minutes
        private val REFRESH_LIMIT = 30.seconds
        private val CATCH_UP_TIME = 2.seconds
        private val RETRY_DELAY = 30.seconds

        @Volatile
        var isRunning = false
            private set

        fun start(context: Context) {
            runCatching { ContextCompat.startForegroundService(context, Intent(context, SayLoConnectionService::class.java)) }
                .onFailure { Timber.w(it, "sayloConnection: start refused") }
        }
    }
}
