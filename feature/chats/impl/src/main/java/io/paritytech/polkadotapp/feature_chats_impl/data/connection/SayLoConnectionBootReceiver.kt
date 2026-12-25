package io.paritytech.polkadotapp.feature_chats_impl.data.connection

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import io.paritytech.polkadotapp.common.domain.privacy.SayLoPrivacy

class SayLoConnectionBootReceiver : BroadcastReceiver() {
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun privacy(): SayLoPrivacy
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return

        val privacy = runCatching {
            EntryPointAccessors.fromApplication(context.applicationContext, Dependencies::class.java).privacy()
        }.getOrNull() ?: return

        if (privacy.settings.value.instantNotifications) SayLoConnectionService.start(context)
    }
}
