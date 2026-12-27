package io.paritytech.polkadotapp.feature_chats_impl.data.update

import android.content.Context
import androidx.core.content.pm.PackageInfoCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import io.paritytech.polkadotapp.common.domain.privacy.SayLoPrivacy
import io.paritytech.polkadotapp.common.utils.runCancellableCatching
import io.paritytech.polkadotapp.feature_chats_impl.domain.update.SayLoUpdate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** Reads which version is the latest from a public file on SayLo's site. Nothing about this phone is sent. */
@Singleton
class SayLoUpdateRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val httpClient: OkHttpClient,
    private val privacy: SayLoPrivacy,
) {
    private val prefs = context.getSharedPreferences("saylo_update", Context.MODE_PRIVATE)
    private val latestFile = MutableStateFlow(prefs.getString(KEY_LATEST, null))
    private val dismissedCode = MutableStateFlow(prefs.getLong(KEY_DISMISSED, 0))

    /** The version to offer, or null when this one is the latest, the user said later or checks are off. */
    fun observeOffer(): Flow<SayLoUpdate?> = combine(latestFile, dismissedCode, privacy.settings) { latest, dismissed, settings ->
        latest?.takeIf { settings.checkUpdates }?.let(::newerThanInstalled)?.takeIf { it.versionCode > dismissed }
    }

    fun dismiss(update: SayLoUpdate) {
        dismissedCode.value = update.versionCode
        prefs.edit().putLong(KEY_DISMISSED, update.versionCode).apply()
    }

    /** The newer version, when there is one that was not notified yet. */
    suspend fun checkForUnnotified(): Result<SayLoUpdate?> = runCancellableCatching {
        if (!privacy.settings.value.checkUpdates) return@runCancellableCatching null

        val latest = withContext(Dispatchers.IO) { download() }
        val update = newerThanInstalled(latest)
        latestFile.value = latest
        prefs.edit().putString(KEY_LATEST, latest).apply()

        update?.takeIf { it.versionCode > prefs.getLong(KEY_NOTIFIED, 0) && it.versionCode > dismissedCode.value }
    }

    fun markNotified(update: SayLoUpdate) = prefs.edit().putLong(KEY_NOTIFIED, update.versionCode).apply()

    private fun download(): String {
        val request = Request.Builder().url(VERSION_URL).build()
        return httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Version file answered ${response.code}")
            response.peekBody(MAX_FILE_BYTES).string()
        }
    }

    private fun newerThanInstalled(file: String): SayLoUpdate? =
        SayLoUpdate.parse(file, language())?.takeIf { it.versionCode > installedCode() }

    private fun language(): String = context.resources.configuration.locales[0].language

    private fun installedCode(): Long =
        PackageInfoCompat.getLongVersionCode(context.packageManager.getPackageInfo(context.packageName, 0))

    private companion object {
        const val VERSION_URL = "https://thewhiterabbitm.github.io/saylo/version.json"
        const val MAX_FILE_BYTES = 16L * 1024
        const val KEY_LATEST = "latest"
        const val KEY_DISMISSED = "dismissed"
        const val KEY_NOTIFIED = "notified"
    }
}
