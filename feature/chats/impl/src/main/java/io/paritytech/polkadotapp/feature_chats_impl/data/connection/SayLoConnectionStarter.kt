package io.paritytech.polkadotapp.feature_chats_impl.data.connection

import android.app.Application
import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import io.paritytech.polkadotapp.common.data.app.AppLifecycleState
import io.paritytech.polkadotapp.common.data.memory.ComputationalScope
import io.paritytech.polkadotapp.common.domain.privacy.SayLoPrivacy
import io.paritytech.polkadotapp.common.presentation.AppInitializer
import io.paritytech.polkadotapp.common.presentation.AppLifecycleObserver
import io.paritytech.polkadotapp.common.utils.runCancellableCatching
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import javax.inject.Inject

class SayLoConnectionStarter @Inject constructor(
    @param:ApplicationContext private val appContext: Context,
    private val privacy: SayLoPrivacy,
    private val appLifecycleObserver: AppLifecycleObserver,
) : AppInitializer {
    context(scope: ComputationalScope)
    override fun initialize(): Result<Unit> = runCancellableCatching {
        // The crash screen lives in its own process and must not bring a crashing service back up.
        if (Application.getProcessName() == appContext.packageName) {
            combine(privacy.settings, appLifecycleObserver.subscribe()) { settings, state ->
                settings.instantNotifications && state == AppLifecycleState.FOREGROUND
            }
                .distinctUntilChanged()
                .filter { it }
                .onEach { SayLoConnectionService.start(appContext) }
                .launchIn(scope)
        }
    }
}
