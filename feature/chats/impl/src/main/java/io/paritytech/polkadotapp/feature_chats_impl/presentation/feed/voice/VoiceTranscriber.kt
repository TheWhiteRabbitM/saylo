package io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.voice

import android.net.Uri
import io.paritytech.polkadotapp.common.utils.InformationSize.Companion.bytes
import io.paritytech.polkadotapp.common.utils.logFailure
import io.paritytech.polkadotapp.common.utils.runCancellableCatching
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageId
import io.paritytech.polkadotapp.feature_chats_impl.data.voice.SpeechModel
import io.paritytech.polkadotapp.feature_chats_impl.data.voice.SpeechModelStore
import io.paritytech.polkadotapp.feature_chats_impl.data.voice.SpeechRecognizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** The words stay in memory only, so they disappear with the app and never outlive their message on disk. */
@Singleton
internal class VoiceTranscriber(
    private val models: SpeechModelStore,
    private val recognizer: SpeechRecognizer,
    private val scope: CoroutineScope,
    private val phoneLanguage: () -> String,
) : VoiceTranscriptController {
    @Inject
    constructor(models: SpeechModelStore, recognizer: SpeechRecognizer) : this(
        models = models,
        recognizer = recognizer,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        phoneLanguage = { Locale.getDefault().language },
    )

    private val transcripts = MutableStateFlow<Map<ChatMessageId, VoiceTranscript>>(emptyMap())

    private val jobs = ConcurrentHashMap<ChatMessageId, Job>()

    // The recognizer takes a lot of memory: one message at a time.
    private val turn = Mutex()

    override fun observe(messageId: ChatMessageId): Flow<VoiceTranscript?> = transcripts.map { it[messageId] }.distinctUntilChanged()

    override fun write(messageId: ChatMessageId, recording: Uri) = start(messageId, recording, canDownload = false)

    override fun downloadAndWrite(messageId: ChatMessageId, recording: Uri) = start(messageId, recording, canDownload = true)

    override fun forget(messageId: ChatMessageId) {
        jobs.remove(messageId)?.cancel()
        transcripts.update { it - messageId }
    }

    private fun start(messageId: ChatMessageId, recording: Uri, canDownload: Boolean) {
        val current = transcripts.value[messageId]
        if (current is VoiceTranscript.Writing || current is VoiceTranscript.Downloading) return

        transcripts.update { it + (messageId to VoiceTranscript.Writing) }
        jobs[messageId] = scope.launch {
            val result = turn.withLock { runCancellableCatching { work(messageId, recording, canDownload) } }
            show(messageId, result.logFailure("Voice message not written out").getOrDefault(VoiceTranscript.Failed))
        }
    }

    private suspend fun work(messageId: ChatMessageId, recording: Uri, canDownload: Boolean): VoiceTranscript {
        var downloadsLeft = if (canDownload) 1 else 0

        // Until the language is known, the one of the phone is the best guess.
        val basics = missing(SpeechModel.VOICE_ACTIVITY, SpeechModel.LANGUAGE)
        if (basics.isNotEmpty()) {
            val needed = basics + missing(SpeechModel.of(phoneLanguage()))
            if (downloadsLeft-- <= 0) return needed.askFirst()
            download(messageId, needed)
        }

        val sound = recognizer.read(recording)
        val language = recognizer.languageOf(sound) ?: return VoiceTranscript.NothingSaid

        val forLanguage = missing(SpeechModel.of(language))
        if (forLanguage.isNotEmpty()) {
            if (downloadsLeft <= 0) return forLanguage.askFirst()
            download(messageId, forLanguage)
        }

        val text = recognizer.write(sound, language)
        return if (text.isEmpty()) VoiceTranscript.NothingSaid else VoiceTranscript.Written(text)
    }

    private suspend fun download(messageId: ChatMessageId, needed: List<SpeechModel>) {
        val total = needed.sumOf { it.size }
        var received = 0L
        show(messageId, VoiceTranscript.Downloading(percent = 0))

        needed.forEach { model ->
            models.download(model) { bytes ->
                received += bytes
                show(messageId, VoiceTranscript.Downloading(percent = (received * 100 / total).toInt()))
            }
        }
        show(messageId, VoiceTranscript.Writing)
    }

    private fun missing(vararg wanted: SpeechModel): List<SpeechModel> = wanted.filterNot(models::isReady)

    private fun List<SpeechModel>.askFirst() = VoiceTranscript.NeedsDownload(sumOf { it.size }.bytes)

    /** Only [start] adds a message: what a forgotten one still reports is dropped. */
    private fun show(messageId: ChatMessageId, transcript: VoiceTranscript) =
        transcripts.update { if (messageId in it) it + (messageId to transcript) else it }
}
