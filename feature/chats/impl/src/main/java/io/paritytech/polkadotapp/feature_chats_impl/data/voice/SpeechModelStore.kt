package io.paritytech.polkadotapp.feature_chats_impl.data.voice

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream
import javax.inject.Inject
import javax.inject.Singleton

/** A file the recognizer needs, compressed as it is on the network. */
internal enum class SpeechModel(val fileName: String, val size: Long, val sha256: String, val languages: Set<String> = emptySet()) {
    VOICE_ACTIVITY(
        fileName = "silero_vad.onnx",
        size = 1_936_861,
        sha256 = "4f4fd094f7d05a852d037c5c190c91fd2c0b87047f4f788da63ad7322e7fbc13",
    ),
    LANGUAGE(
        fileName = "tinylid.bin",
        size = 3_878_012,
        sha256 = "3c5a84e8ef21c8245f07a9fe1f3ea2c0bf1366b2a2db7ecc26668d491ecf8e79",
    ),
    EN_ES_IT_PT(
        fileName = "en-es-it-pt.tzf",
        size = 32_201_841,
        sha256 = "7f2dcfcf16abd076769291aff538afa48ae08697c1ec69b90c7b9896f28b2e20",
        languages = setOf("en", "es", "it", "pt"),
    ),
    FR_DE(
        fileName = "fr-de.tzf",
        size = 32_274_593,
        sha256 = "bad824503ae2250abab9004e36e863746e540209e01200a2294314e185a6b226",
        languages = setOf("fr", "de"),
    );

    companion object {
        val LANGUAGES: List<String> = entries.flatMap { it.languages }

        fun of(language: String): SpeechModel = entries.firstOrNull { language in it.languages } ?: EN_ES_IT_PT
    }
}

/**
 * The files of the recognizer. They come from the public page of the TinyASR project, one time, when the user asks for them.
 * A file is used only if it is exactly the one SayLo was tried with.
 */
@Singleton
internal class SpeechModelStore @Inject constructor(
    @ApplicationContext private val context: Context,
    httpClient: OkHttpClient,
) {
    private val httpClient = httpClient.newBuilder().callTimeout(0, TimeUnit.MILLISECONDS).build()

    fun isReady(model: SpeechModel): Boolean = file(model).exists()

    fun path(model: SpeechModel): String = file(model).path

    /** @param onProgress how many bytes arrived with each step. */
    suspend fun download(model: SpeechModel, onProgress: (Long) -> Unit) = withContext(Dispatchers.IO) {
        val target = file(model)
        val compressed = File(target.path + ".gz")
        val unpacked = File(target.path + ".tmp")
        target.parentFile?.mkdirs()

        try {
            fetch(model, compressed, onProgress)
            GZIPInputStream(compressed.inputStream()).use { input -> unpacked.outputStream().use(input::copyTo) }
            if (!unpacked.renameTo(target)) throw IOException("Speech model not stored")
        } finally {
            compressed.delete()
            unpacked.delete()
        }
    }

    private suspend fun fetch(model: SpeechModel, target: File, onProgress: (Long) -> Unit) {
        val digest = MessageDigest.getInstance("SHA-256")
        val request = Request.Builder().url("$SOURCE_URL/${model.fileName}.gz").build()

        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Speech model answered ${response.code}")

            var received = 0L
            target.outputStream().use { output ->
                val input = response.body?.byteStream() ?: throw IOException("Speech model is empty")
                val buffer = ByteArray(BUFFER_SIZE)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = input.read(buffer)
                    if (read < 0) break

                    received += read
                    if (received > model.size) throw IOException("Speech model is too long")
                    digest.update(buffer, 0, read)
                    output.write(buffer, 0, read)
                    onProgress(read.toLong())
                }
            }
        }

        if (digest.digest().joinToString("") { "%02x".format(it) } != model.sha256) throw IOException("Speech model is not the expected one")
    }

    private fun file(model: SpeechModel) = File(context.noBackupFilesDir, "speech/$VERSION/${model.fileName}")

    private companion object {
        const val VERSION = "c2e03f26442ab2e4b9e14c3919a85eede2f86d84"
        const val SOURCE_URL = "https://raw.githubusercontent.com/dkaraush/tinyasr/$VERSION/models"
        const val BUFFER_SIZE = 64 * 1024
    }
}
