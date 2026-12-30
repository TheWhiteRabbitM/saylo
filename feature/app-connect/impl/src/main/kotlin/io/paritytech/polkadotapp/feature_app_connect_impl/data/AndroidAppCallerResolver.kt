package io.paritytech.polkadotapp.feature_app_connect_impl.data

import android.content.Context
import android.content.pm.PackageManager
import dagger.hilt.android.qualifiers.ApplicationContext
import io.paritytech.polkadotapp.feature_app_connect_impl.domain.AppCaller
import io.paritytech.polkadotapp.feature_app_connect_impl.domain.AppCallerResolver
import timber.log.Timber
import java.security.MessageDigest
import javax.inject.Inject

internal class AndroidAppCallerResolver @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : AppCallerResolver {
    override fun resolve(packageName: String): AppCaller? = runCatching {
        val packageManager = context.packageManager
        val info = packageManager.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        val signers = info.signingInfo?.apkContentsSigners.orEmpty()
        val application = info.applicationInfo
        if (signers.isEmpty() || application == null) return@runCatching null

        AppCaller(
            packageName = packageName,
            certificate = signers.map { sha256(it.toByteArray()) }.sorted().joinToString(","),
            label = cleanAppLabel(packageManager.getApplicationLabel(application).toString(), packageName),
        )
    }
        .onFailure { Timber.w(it, "Calling app could not be identified") }
        .getOrNull()

    private fun sha256(bytes: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}

private const val MAX_LABEL_LENGTH = 40

/** Drops line breaks and the invisible characters that could reorder the sentence the label is shown in. */
internal fun cleanAppLabel(label: String, packageName: String): String =
    label
        .filterNot { it.isISOControl() || it.category in INVISIBLE }
        .trim()
        .take(MAX_LABEL_LENGTH)
        .ifEmpty { packageName }

private val INVISIBLE = setOf(CharCategory.FORMAT, CharCategory.LINE_SEPARATOR, CharCategory.PARAGRAPH_SEPARATOR)
