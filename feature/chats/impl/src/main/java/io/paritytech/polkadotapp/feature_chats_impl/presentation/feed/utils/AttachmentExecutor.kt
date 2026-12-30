package io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.utils

import io.paritytech.polkadotapp.common.utils.logFailure
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.activity.result.ActivityResult
import io.paritytech.polkadotapp.common.data.storage.file.FileProvider
import io.paritytech.polkadotapp.common.presentation.resources.ContextManager
import io.paritytech.polkadotapp.common.utils.ActivityResultExecutor
import io.paritytech.polkadotapp.common.utils.CoroutineDispatchers
import io.paritytech.polkadotapp.common.utils.InformationSize
import io.paritytech.polkadotapp.common.utils.InformationSize.Companion.bytes
import io.paritytech.polkadotapp.common.utils.runCancellableCatching
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import javax.inject.Inject

data class AttachmentResult(
    val uri: Uri,
    val mimeType: String,
    val size: InformationSize,
    val fileName: String? = null,
)

class AttachmentExecutor @Inject constructor(
    private val contextManager: ContextManager,
    private val fileProvider: FileProvider,
    private val dispatchers: CoroutineDispatchers,
) : ActivityResultExecutor<AttachmentResult?>(contextManager, dispatchers) {
    private var cameraFile: File? = null
    private var cameraAllowed: Boolean = true

    override fun createIntent(): Intent {
        val getContentIntent = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "*/*"
            addCategory(Intent.CATEGORY_OPENABLE)
        }

        val cameraIntent = if (cameraAllowed) {
            val file = fileProvider.generateTempFile("camera_capture/${System.currentTimeMillis()}.jpg")
            cameraFile = file

            Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
                putExtra(MediaStore.EXTRA_OUTPUT, fileProvider.uriOf(file))
                addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }
        } else {
            null
        }

        return Intent.createChooser(getContentIntent, null).apply {
            if (cameraIntent != null) {
                putExtra(Intent.EXTRA_INITIAL_INTENTS, arrayOf(cameraIntent))
            }
        }
    }

    override fun handleResult(result: ActivityResult): Result<AttachmentResult?> {
        if (result.resultCode != Activity.RESULT_OK) {
            cameraFile?.delete()
            return Result.success(null)
        }

        val pickedFromGallery = result.data?.data
        if (pickedFromGallery != null) {
            cameraFile?.delete()
        }

        val uri = pickedFromGallery ?: cameraFile?.let(fileProvider::uriOf)
            ?: return Result.failure(IllegalStateException("No file URI received"))

        val contentResolver = contextManager.applicationContext.contentResolver
        val mimeType = contentResolver.getType(uri) ?: "application/octet-stream"
        val described = runCatching {
            contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val size = if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) cursor.getLong(sizeIndex) else 0L
                size to (if (nameIndex >= 0) cursor.getString(nameIndex) else null)
            }
        }.logFailure("Picked file not described").getOrNull()

        // A size of zero means unknown: it is measured on the copy.
        return Result.success(
            AttachmentResult(
                uri = uri,
                mimeType = mimeType,
                size = (described?.first ?: 0L).coerceAtLeast(0L).bytes,
                fileName = described?.second?.takeUnless { mimeType.startsWith("image/") || mimeType.startsWith("video/") },
            )
        )
    }

    /** For a picture that did not come from the picker; whoever provides it may not tell its size, so it is measured. */
    suspend fun describe(uri: Uri, mimeType: String): Result<AttachmentResult> = runCancellableCatching {
        val size = withContext(dispatchers.io) {
            contextManager.applicationContext.contentResolver.openInputStream(uri)?.use { it.readBytes().size }
        } ?: throw FileNotFoundException("Cannot open file: $uri")

        AttachmentResult(uri = uri, mimeType = mimeType, size = size.bytes)
    }

    // TODO: temporary quick solution for camera permissions
    // later we are going to rework it with in-app custom picker anyway
    fun setCameraAllowed(isAllowed: Boolean) {
        cameraAllowed = isAllowed
    }
}
