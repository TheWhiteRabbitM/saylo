package io.paritytech.polkadotapp.feature_chats_impl.data.voice

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import io.paritytech.polkadotapp.common.data.storage.file.FileProvider
import io.paritytech.polkadotapp.common.utils.logFailure
import io.paritytech.polkadotapp.feature_chats_impl.data.storage.UPLOADS_DIRECTORY
import io.paritytech.polkadotapp.feature_chats_impl.data.storage.VideoMetadataCleaner
import java.io.File
import javax.inject.Inject

private const val RECORDING_FILE = "$UPLOADS_DIRECTORY/voice-recording.m4a"
private const val SAMPLE_RATE = 16_000

// Half a minute still fits in the 90 KB the Bulletin chain takes when no HOP server answers.
private const val BIT_RATE = 24_000

const val VOICE_MIME_TYPE = "audio/mp4"

class VoiceRecorder @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val fileProvider: FileProvider,
    private val metadataCleaner: VideoMetadataCleaner,
) {
    private var recorder: MediaRecorder? = null

    fun start(): Result<Unit> {
        release()
        val newRecorder = createRecorder()
        recorder = newRecorder

        return runCatching {
            with(newRecorder) {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioChannels(1)
                setAudioSamplingRate(SAMPLE_RATE)
                setAudioEncodingBitRate(BIT_RATE)
                setOutputFile(recordingFile())
                prepare()
                start()
            }
        }.onFailure { discard() }
    }

    /** The loudest sound since the last call, from 0 to 1. */
    fun level(): Float = runCatching { recorder?.maxAmplitude ?: 0 }.getOrDefault(0) / Short.MAX_VALUE.toFloat()

    /** @return the finished recording, or null when nothing usable was recorded. */
    fun stop(): File? {
        val file = recordingFile()
        val finished = runCatching {
            recorder?.stop()
            metadataCleaner.clean(file)
        }.logFailure("VoiceRecorder.stop")

        release()
        if (finished.isFailure) file.delete()
        return file.takeIf { it.length() > 0 }
    }

    fun discard() {
        release()
        recordingFile().delete()
    }

    private fun release() {
        recorder?.release()
        recorder = null
    }

    private fun recordingFile(): File = fileProvider.getFileInScopedStorage(RECORDING_FILE)

    @Suppress("DEPRECATION")
    private fun createRecorder(): MediaRecorder =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else MediaRecorder()
}
