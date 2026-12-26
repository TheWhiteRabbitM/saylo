package io.paritytech.polkadotapp.feature_chats_impl.domain.scheduled

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.paritytech.polkadotapp.feature_chats_impl.data.worker.SayLoDeliveryWorker

/** The time of a scheduled message has come. */
class ScheduledMessageReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = SayLoDeliveryWorker.enqueue(context)
}
