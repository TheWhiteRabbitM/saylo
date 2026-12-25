package io.paritytech.polkadotapp.tools_remoteconfig_impl.data.sources

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import io.paritytech.polkadotapp.tools_remoteconfig_impl.data.RemoteConfigDataSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.json.JSONObject
import javax.inject.Inject

/**
 * SayLo: serves runtime config from the bundled `assets/saylo_config.json` instead of Firebase Remote Config,
 * so the app runs without a Firebase project. Keys that are not in the file read as empty / false / 0.
 */
class LocalConfigDataSource @Inject constructor(
    @ApplicationContext private val context: Context,
) : RemoteConfigDataSource {
    private val values: JSONObject by lazy {
        context.assets.open(ASSET_NAME).bufferedReader().use { JSONObject(it.readText()) }
    }

    override fun init() = Unit

    override suspend fun sync(): Result<Unit> = Result.success(Unit)

    override suspend fun getString(key: String): String {
        val raw = values.opt(key) ?: return ""
        return if (raw is String) raw else raw.toString()
    }

    override suspend fun getBoolean(key: String): Boolean = values.optBoolean(key, false)

    override suspend fun getLong(key: String): Long = values.optLong(key, 0L)

    override fun configUpdates(): Flow<Set<String>> = emptyFlow()

    private companion object {
        const val ASSET_NAME = "saylo_config.json"
    }
}
