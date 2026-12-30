package io.paritytech.polkadotapp.feature_app_connect_impl.data

import io.paritytech.polkadotapp.common.data.storage.preferences.Preferences
import io.paritytech.polkadotapp.feature_app_connect_api.domain.AppPermission
import io.paritytech.polkadotapp.feature_app_connect_api.domain.ConnectedApp
import io.paritytech.polkadotapp.feature_app_connect_api.domain.ConnectedAppsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class RealConnectedAppsRepository @Inject constructor(
    private val preferences: Preferences,
) : ConnectedAppsRepository {
    override fun observe(): Flow<List<ConnectedApp>> = preferences.stringFlow(KEY).map(::decode)

    override fun find(packageName: String, certificate: String): ConnectedApp? =
        read().find { it.packageName == packageName && it.certificate == certificate }

    @Synchronized
    override fun connect(app: ConnectedApp) = write(read().filterNot { it.packageName == app.packageName } + app)

    @Synchronized
    override fun disconnect(packageName: String) = write(read().filterNot { it.packageName == packageName })

    private fun read(): List<ConnectedApp> = decode(preferences.getString(KEY))

    private fun write(apps: List<ConnectedApp>) {
        val stored = apps.map { StoredApp(it.packageName, it.certificate, it.label, it.permissions.map(AppPermission::key)) }
        preferences.putString(KEY, Json.encodeToString(stored))
    }

    private fun decode(value: String?): List<ConnectedApp> {
        if (value == null) return emptyList()
        return runCatching { Json.decodeFromString<List<StoredApp>>(value) }
            .onFailure { Timber.e(it, "Connected apps could not be read") }
            .getOrDefault(emptyList())
            .map { ConnectedApp(it.packageName, it.certificate, it.label, AppPermission.fromKeys(it.permissions)) }
    }

    @Serializable
    private class StoredApp(
        val packageName: String,
        val certificate: String,
        val label: String,
        // Missing in apps connected before there were permissions.
        val permissions: List<String> = emptyList(),
    )

    private companion object {
        const val KEY = "saylo_connected_apps"
    }
}
