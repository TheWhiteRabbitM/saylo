package io.paritytech.polkadotapp.common.presentation.share

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private const val APK_MIME_TYPE = "application/vnd.android.package-archive"

/** Hands this phone's own copy of the app to the system share sheet, so it can be passed on without a store. */
suspend fun shareSayLoApp(context: Context, chooserTitle: String): Result<Unit> = runCatching {
    val info = context.applicationInfo
    // A split install is several files: the base alone would not run on the other phone.
    check(info.splitSourceDirs.isNullOrEmpty()) { "App is installed as split APKs" }

    val copy = withContext(Dispatchers.IO) {
        val source = File(info.sourceDir)
        val directory = File(context.cacheDir, "share").apply { mkdirs() }
        File(directory, "SayLo.apk").also { source.copyTo(it, overwrite = true) }
    }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", copy)
    val send = Intent(Intent.ACTION_SEND)
        .setType(APK_MIME_TYPE)
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = android.content.ClipData.newRawUri("SayLo", uri)

    context.startActivity(Intent.createChooser(send, chooserTitle))
}
