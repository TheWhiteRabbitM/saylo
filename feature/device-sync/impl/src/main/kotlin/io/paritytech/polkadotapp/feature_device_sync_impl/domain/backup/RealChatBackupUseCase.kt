package io.paritytech.polkadotapp.feature_device_sync_impl.domain.backup

import io.novasama.substrate_sdk_android.koltinx_serialization_scale.binary.BinaryScale
import io.novasama.substrate_sdk_android.koltinx_serialization_scale.binary.decodeFromByteArray
import io.novasama.substrate_sdk_android.koltinx_serialization_scale.binary.encodeToByteArray
import io.paritytech.polkadotapp.common.domain.model.AccountId
import io.paritytech.polkadotapp.common.domain.model.X25519PrivateKey
import io.paritytech.polkadotapp.common.utils.InformationSize.Companion.kilobytes
import io.paritytech.polkadotapp.common.utils.logFailure
import io.paritytech.polkadotapp.common.utils.runCancellableCatching
import io.paritytech.polkadotapp.feature_account_api.data.repository.AccountRepository
import io.paritytech.polkadotapp.feature_chats_api.domain.interactors.AddContactUseCase
import io.paritytech.polkadotapp.feature_chats_api.domain.interactors.ChatBackupContentUseCase
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageSyncCursor
import io.paritytech.polkadotapp.feature_chats_api.domain.model.SyncedMessagePlacement
import io.paritytech.polkadotapp.feature_device_sync_api.domain.backup.ChatBackupException
import io.paritytech.polkadotapp.feature_device_sync_api.domain.backup.ChatBackupException.Reason
import io.paritytech.polkadotapp.feature_device_sync_api.domain.backup.ChatBackupSummary
import io.paritytech.polkadotapp.feature_device_sync_api.domain.backup.ChatBackupUseCase
import io.paritytech.polkadotapp.feature_device_sync_api.domain.backup.ChatRestoreSummary
import io.paritytech.polkadotapp.feature_device_sync_impl.data.backup.ChatBackupReader
import io.paritytech.polkadotapp.feature_device_sync_impl.data.backup.ChatBackupRecord
import io.paritytech.polkadotapp.feature_device_sync_impl.data.backup.ChatBackupRecordType
import io.paritytech.polkadotapp.feature_device_sync_impl.data.backup.ChatBackupWriter
import io.paritytech.polkadotapp.feature_device_sync_impl.data.mappers.toDomain
import io.paritytech.polkadotapp.feature_device_sync_impl.data.mappers.toScale
import io.paritytech.polkadotapp.feature_device_sync_impl.data.model.scale.SyncMessageScale
import io.paritytech.polkadotapp.feature_device_sync_impl.data.sync.SyncEntityChunker
import io.paritytech.polkadotapp.feature_device_sync_impl.domain.engine.ChatStateEntityCollector
import io.paritytech.polkadotapp.feature_device_sync_impl.domain.engine.ChatStateEntityCollector.Companion.NOTHING_SYNCED_CHECKPOINT
import io.paritytech.polkadotapp.feature_device_sync_impl.domain.engine.CoinageStateEntityCollector
import io.paritytech.polkadotapp.feature_device_sync_impl.domain.engine.ContactEntityCollector
import io.paritytech.polkadotapp.feature_device_sync_impl.domain.engine.SeenStateEntityCollector
import io.paritytech.polkadotapp.feature_device_sync_impl.domain.engine.SyncEntity
import io.paritytech.polkadotapp.feature_device_sync_impl.domain.engine.SyncEntityApplier
import io.paritytech.polkadotapp.feature_device_sync_impl.domain.engine.SyncMessage
import io.paritytech.polkadotapp.feature_device_sync_impl.domain.engine.SyncUpdate
import io.paritytech.polkadotapp.feature_statement_store_api.domain.OurDeviceKeypairProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.InputStream
import java.io.OutputStream
import javax.inject.Inject

private const val MESSAGE_PAGE_SIZE = 200
private const val UNUSED_UPDATE_ID = 0u
private val RECORD_BUDGET = 60.kilobytes

/** Part of the backup file format: never change it. */
@Serializable
internal class ChatBackupHeader(val accountId: ByteArray, val createdAt: ULong)

class RealChatBackupUseCase @Inject constructor(
    private val accountRepository: AccountRepository,
    private val contactCollector: ContactEntityCollector,
    private val chatStateCollector: ChatStateEntityCollector,
    private val seenStateCollector: SeenStateEntityCollector,
    private val coinageStateCollector: CoinageStateEntityCollector,
    private val chatContent: ChatBackupContentUseCase,
    private val addContactUseCase: AddContactUseCase,
    private val applier: SyncEntityApplier,
    private val ourDeviceKeypairProvider: OurDeviceKeypairProvider,
) : ChatBackupUseCase {
    private val chunker = SyncEntityChunker(RECORD_BUDGET)

    override suspend fun export(
        output: OutputStream,
        password: String,
        includeHiddenChats: Boolean,
    ): Result<ChatBackupSummary> = withContext(Dispatchers.IO) {
        runCancellableCatching {
            val isIncluded = { account: AccountId -> chatContent.isChatIncluded(account, includeHiddenChats) }
            val writer = ChatBackupWriter(output, password)
            val counter = Counter()

            val header = ChatBackupHeader(accountId = ourAccountId().value, createdAt = System.currentTimeMillis().toULong())
            writer.write(ChatBackupRecordType.HEADER, BinaryScale.encodeToByteArray<ChatBackupHeader>(header))
            // Contacts write to this key: without it a new phone would show the old chats but could not go on with them.
            writer.write(ChatBackupRecordType.DEVICE_KEY, ourDeviceKeypairProvider.get().privateKey.bytes.value)

            val chatState = contactCollector.collect(NOTHING_SYNCED_CHECKPOINT) + chatStateCollector.collect(NOTHING_SYNCED_CHECKPOINT)
            writer.writeEntities(chatState, isIncluded, counter)
            writeMessages(writer, includeHiddenChats, isIncluded, counter)

            val trailingState = seenStateCollector.collect(NOTHING_SYNCED_CHECKPOINT) + coinageStateCollector.collect(NOTHING_SYNCED_CHECKPOINT)
            writer.writeEntities(trailingState, isIncluded, counter)

            chatContent.exportLocalState(includeHiddenChats).collect { writer.write(ChatBackupRecordType.LOCAL_STATE, it) }
            writer.finish()

            counter.toSummary()
        }.logFailure("Saving the chat backup failed")
    }

    override suspend fun verify(open: () -> InputStream, password: String): Result<ChatBackupSummary> = withContext(Dispatchers.IO) {
        runCancellableCatching { readAndCheck(open, password).toSummary() }
            .logFailure("Checking the chat backup failed")
    }

    override suspend fun restore(open: () -> InputStream, password: String): Result<ChatRestoreSummary> = withContext(Dispatchers.IO) {
        runCancellableCatching {
            val found = readAndCheck(open, password)
            val target = RestoreTarget(
                knownContacts = addContactUseCase.subscribeContactAccountIds().first(),
                hasChats = addContactUseCase.getEstablishedContactsAddedAfter(NOTHING_SYNCED_CHECKPOINT).isNotEmpty(),
            )
            found.deviceKey?.let { restoreDeviceKey(it, target) }
            restoreContacts(found.contacts - target.knownContacts)
            forEachRecord(open, password) { record -> restoreRecord(record, target) }

            ChatRestoreSummary(
                contacts = found.contacts.count { it in addContactUseCase.subscribeContactAccountIds().first() },
                messages = found.messages,
                reconnectNeeded = target.hasOtherDeviceKey && found.contacts.any { it !in target.knownContacts },
            )
        }.logFailure("Restoring the chat backup failed")
    }

    private suspend fun writeMessages(
        writer: ChatBackupWriter,
        includeHiddenChats: Boolean,
        isIncluded: (AccountId) -> Boolean,
        counter: Counter,
    ) {
        var cursor: ChatMessageSyncCursor? = null
        do {
            currentCoroutineContext().ensureActive()
            val page = chatContent.getMessagePage(after = cursor, limit = MESSAGE_PAGE_SIZE, includeHidden = includeHiddenChats)
            writer.writeEntities(listOf(SyncEntity.Messages(page.messages)), isIncluded, counter)
            cursor = page.nextCursor
        } while (cursor != null)
    }

    private fun ChatBackupWriter.writeEntities(entities: List<SyncEntity>, isIncluded: (AccountId) -> Boolean, counter: Counter) {
        val included = entities.mapNotNull { it.forBackup(isIncluded) }
        included.forEach(counter::add)
        chunker.chunk(included).forEach { chunk ->
            val message: SyncMessage = SyncMessage.Update(SyncUpdate(UNUSED_UPDATE_ID, chunk, NOTHING_SYNCED_CHECKPOINT))
            write(ChatBackupRecordType.SYNC, BinaryScale.encodeToByteArray<SyncMessageScale>(message.toScale()))
        }
    }

    /** Goes through the whole file, so that nothing is touched when it turns out to be cut or damaged. */
    private suspend fun readAndCheck(open: () -> InputStream, password: String): Counter {
        val ourAccountId = ourAccountId()
        val counter = Counter()
        var isFirst = true

        forEachRecord(open, password) { record ->
            if (isFirst != (record.type == ChatBackupRecordType.HEADER)) throw ChatBackupException(Reason.DAMAGED)
            isFirst = false

            when (record.type) {
                ChatBackupRecordType.HEADER -> {
                    val header = BinaryScale.decodeFromByteArray<ChatBackupHeader>(record.payload)
                    if (!header.accountId.contentEquals(ourAccountId.value)) throw ChatBackupException(Reason.OTHER_ACCOUNT)
                }

                ChatBackupRecordType.DEVICE_KEY -> counter.deviceKey = record.payload
                ChatBackupRecordType.SYNC -> record.entities().forEach(counter::add)
                else -> Unit
            }
        }
        if (isFirst) throw ChatBackupException(Reason.DAMAGED)

        return counter
    }

    private suspend fun forEachRecord(open: () -> InputStream, password: String, action: suspend (ChatBackupRecord) -> Unit) {
        open().buffered().use { input ->
            val reader = ChatBackupReader(input, password)
            while (true) {
                currentCoroutineContext().ensureActive()
                action(reader.next() ?: break)
            }
        }
    }

    private suspend fun restoreRecord(record: ChatBackupRecord, target: RestoreTarget) {
        when (record.type) {
            ChatBackupRecordType.SYNC -> record.entities().forEach { restoreEntity(it, target) }
            ChatBackupRecordType.LOCAL_STATE -> runCancellableCatching { chatContent.importLocalState(record.payload) }
                .logFailure("Chat backup: a group or settings record was not restored")

            ChatBackupRecordType.HEADER, ChatBackupRecordType.DEVICE_KEY, ChatBackupRecordType.END -> Unit
        }
    }

    // Contacts of this phone already write to its current key, so it is only replaced while there are none.
    private suspend fun restoreDeviceKey(saved: ByteArray, target: RestoreTarget) {
        if (saved.contentEquals(ourDeviceKeypairProvider.get().privateKey.bytes.value)) return

        if (target.hasChats) {
            target.hasOtherDeviceKey = true
        } else {
            ourDeviceKeypairProvider.importPrivateKey(X25519PrivateKey.fromDerivedBytes(saved))
        }
    }

    private suspend fun restoreEntity(entity: SyncEntity, target: RestoreTarget) {
        val placement = if (target.hasChats) SyncedMessagePlacement.BY_TIMESTAMP else SyncedMessagePlacement.SENDER_ORDER

        when (entity) {
            is SyncEntity.Messages -> entity.messages.forEach { message ->
                runCancellableCatching { chatContent.restoreMessage(message, placement) }
                    .logFailure("Chat backup: a message was not restored")
            }

            is SyncEntity.ChatsAdded -> Unit

            // For contacts already here this phone knows better than the backup, a later unblock included.
            is SyncEntity.ChatsBlocked, is SyncEntity.OutgoingRequestsAdded ->
                entity.forBackup { it !in target.knownContacts }?.let { apply(it, placement) }

            else -> entity.forBackup { true }?.let { apply(it, placement) }
        }
    }

    /** All at once: they are looked up on the chain, and without them the messages have no chat to go to. */
    private suspend fun restoreContacts(missing: Set<AccountId>) {
        if (missing.isEmpty()) return
        addContactUseCase.addAlreadyEstablishedContactsById(missing.toList())
            .getOrElse { throw ChatBackupException(Reason.CONTACTS_UNAVAILABLE, it) }
    }

    private suspend fun apply(entity: SyncEntity, placement: SyncedMessagePlacement) {
        applier.applyUntilFirstFailure(SyncUpdate(UNUSED_UPDATE_ID, listOf(entity), NOTHING_SYNCED_CHECKPOINT), placement)
            .logFailure("Chat backup: part of the chat state was not restored")
    }

    private fun ChatBackupRecord.entities(): List<SyncEntity> {
        val message = runCatching { BinaryScale.decodeFromByteArray<SyncMessageScale>(payload).toDomain() }
            .getOrElse { throw ChatBackupException(Reason.NEWER_VERSION, it) }
        return (message as? SyncMessage.Update)?.update?.entities.orEmpty()
    }

    private suspend fun ourAccountId(): AccountId = accountRepository.getWalletAccount().defaultAccountId()

    private class RestoreTarget(val knownContacts: Set<AccountId>, val hasChats: Boolean) {
        var hasOtherDeviceKey = false
    }

    private class Counter {
        val contacts = mutableSetOf<AccountId>()
        var messages = 0
        var deviceKey: ByteArray? = null

        fun add(entity: SyncEntity) {
            when (entity) {
                is SyncEntity.ChatsAdded -> contacts += entity.contacts
                is SyncEntity.Messages -> messages += entity.messages.size
                else -> Unit
            }
        }

        fun toSummary() = ChatBackupSummary(contacts = contacts.size, messages = messages)
    }
}
