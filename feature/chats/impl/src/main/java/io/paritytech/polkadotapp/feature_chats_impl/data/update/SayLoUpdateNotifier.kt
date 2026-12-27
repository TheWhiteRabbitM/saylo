package io.paritytech.polkadotapp.feature_chats_impl.data.update

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import io.paritytech.polkadotapp.feature_chats_impl.domain.update.SayLoUpdate
import javax.inject.Inject
import io.paritytech.polkadotapp.common.R as RCommon

class SayLoUpdateNotifier @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    @SuppressLint("MissingPermission")
    fun notify(update: SayLoUpdate): Boolean {
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return false

        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                .setName(context.getString(RCommon.string.update_channel_name))
                .build()
        )

        val openDownload = PendingIntent.getActivity(
            context,
            0,
            Intent(Intent.ACTION_VIEW, Uri.parse(update.downloadUrl)),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val text = update.notes.ifEmpty { context.getString(RCommon.string.update_notification_text) }

        manager.notify(
            NOTIFICATION_ID,
            NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(RCommon.drawable.ic_notification_default)
                .setContentTitle(context.getString(RCommon.string.update_title, update.versionName))
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(openDownload)
                .setAutoCancel(true)
                .build()
        )
        return true
    }

    private companion object {
        const val CHANNEL_ID = "saylo_updates"
        const val NOTIFICATION_ID = 7202
    }
}
