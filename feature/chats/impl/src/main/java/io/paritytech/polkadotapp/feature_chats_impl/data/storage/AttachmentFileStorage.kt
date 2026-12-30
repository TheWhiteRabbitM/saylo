package io.paritytech.polkadotapp.feature_chats_impl.data.storage

import android.net.Uri
import android.webkit.MimeTypeMap
import io.novasama.substrate_sdk_android.extensions.toHexString
import io.paritytech.polkadotapp.common.data.storage.file.ContentResolver
import io.paritytech.polkadotapp.common.data.storage.file.FileProvider
import io.paritytech.polkadotapp.common.domain.model.DataByteArray
import io.paritytech.polkadotapp.common.utils.CoroutineDispatchers
import io.paritytech.polkadotapp.common.utils.InformationSize
import io.paritytech.polkadotapp.common.utils.InformationSize.Companion.megabytes
import io.paritytech.polkadotapp.common.utils.readNBytesCompat
import io.paritytech.polkadotapp.common.utils.skipNBytesCompat
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageId
import io.paritytech.polkadotapp.feature_chats_impl.data.hop.HopService
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import javax.inject.Inject

internal val MAX_ATTACHMENT_SIZE = 128.megabytes

internal const val UPLOADS_DIRECTORY = "uploads"

class AttachmentFileStorage @Inject constructor(
    private val contentResolver: ContentResolver,
    private val fileProvider: FileProvider,
    private val coroutineDispatchers: CoroutineDispatchers,
    private val videoMetadataCleaner: VideoMetadataCleaner,
) {
    suspend fun copyToLocalStorage(contentUri: Uri, mimeType: String): Uri = withContext(coroutineDispatchers.io) {
        val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType)
        val localFile = fileProvider.getFileInScopedStorage("$UPLOADS_DIRECTORY/${System.currentTimeMillis()}.$extension")

        contentResolver.openInputStream(contentUri)?.use { input ->
            localFile.outputStream().use { output ->
                input.copyTo(output)
            }
        } ?: throw FileNotFoundException("Cannot open file: $contentUri")

        if (mimeType.startsWith("video/")) {
            runCatching { videoMetadataCleaner.clean(localFile) }
                .onFailure { localFile.delete() }
                .getOrElse { throw it }
        }

        fileProvider.uriOf(localFile)
    }

    suspend fun readFileBytes(uri: Uri): ByteArray = withContext(coroutineDispatchers.io) {
        contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw FileNotFoundException("Cannot open file: $uri")
    }

    suspend fun sizeOf(uri: Uri): InformationSize = withContext(coroutineDispatchers.io) {
        contentResolver.querySize(uri) ?: throw FileNotFoundException("Cannot read size of file: $uri")
    }

    fun readChunks(uri: Uri, fromChunk: Int): Flow<ByteArray> = flow {
        val input = withContext(coroutineDispatchers.io) { contentResolver.openInputStream(uri) }
            ?: throw FileNotFoundException("Cannot open file: $uri")

        input.use {
            withContext(coroutineDispatchers.io) { input.skipNBytesCompat(fromChunk.toLong() * HopService.CHUNK_SIZE_BYTES) }

            while (true) {
                val chunk = withContext(coroutineDispatchers.io) { input.readNBytesCompat(HopService.CHUNK_SIZE_BYTES) }
                if (chunk.isEmpty()) break

                emit(chunk)
            }
        }
    }

    /** Up to beta.9 downloads were named after the time only, so deleting a message could not find its file. */
    fun getUnnamedDownloads(): List<File> =
        fileProvider.getFileInScopedStorage("downloads").listFiles { file -> UNNAMED_DOWNLOAD.matches(file.name) }.orEmpty().toList()

    /** Starts with the message id, which is how the files of a deleted message are found. */
    fun getAttachmentDownloadFile(messageId: ChatMessageId, identifier: DataByteArray, mimeType: String): File {
        val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType)
        val name = "${messageId.replace(UNSAFE_FILE_NAME_CHARACTERS, "_")}-${identifier.value.toHexString()}"
        return fileProvider.getFileInScopedStorage("downloads/$name.$extension")
    }

    private companion object {
        val UNNAMED_DOWNLOAD = Regex("[0-9]{13}\\.[A-Za-z0-9]+")
        val UNSAFE_FILE_NAME_CHARACTERS = Regex("[^A-Za-z0-9-]")
    }
}

class FileTooLargeException(
    val actualSize: InformationSize,
    val maxSize: InformationSize
) : IllegalArgumentException("File size $actualSize exceeds maximum allowed $maxSize")
