package io.paritytech.polkadotapp.feature_chats_impl.domain.lifecycle

import io.paritytech.polkadotapp.common.data.memory.ComputationalScope
import io.paritytech.polkadotapp.common.presentation.AppInitializer
import io.paritytech.polkadotapp.common.utils.runCancellableCatching
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessage
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ChatMessageRepository
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.FileDownloadRepository
import io.paritytech.polkadotapp.feature_chats_impl.data.storage.AttachmentFileStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

/** Deletes photos and files left on the phone by messages that vanished before SayLo could find their files. */
class SayLoLostDownloadsCleaner @Inject constructor(
    private val attachmentFileStorage: AttachmentFileStorage,
    private val chatMessageRepository: ChatMessageRepository,
    private val fileDownloadRepository: FileDownloadRepository,
) : AppInitializer {
    context(scope: ComputationalScope)
    override fun initialize(): Result<Unit> = runCatching {
        scope.launch(Dispatchers.IO) { clean() }
    }

    internal suspend fun clean(): Result<Unit> = runCancellableCatching {
        val files = attachmentFileStorage.getUnnamedDownloads()
        if (files.isEmpty()) return@runCancellableCatching

        // Read before the messages: a download that ends in between is then found in one of the two.
        val downloading = fileDownloadRepository.observeActive().first().mapNotNull { it.filePath?.substringAfterLast('/') }
        val shown = chatMessageRepository.getRichTextMessages()
            .flatMap { (it.content as? ChatMessage.Content.RichText)?.attachments.orEmpty() }
            .mapNotNull { it.uri?.lastPathSegment?.substringAfterLast('/') }
        val needed = (downloading + shown).toSet()

        val lost = files.filter { it.name !in needed }
        lost.forEach { it.delete() }
        if (lost.isNotEmpty()) Timber.i("Deleted ${lost.size} files of vanished messages")
    }.onFailure { Timber.w(it, "Files of vanished messages not cleaned") }
}
