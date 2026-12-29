package io.paritytech.polkadotapp.feature_chats_impl.domain.backup

import io.novasama.substrate_sdk_android.extensions.fromHex
import io.novasama.substrate_sdk_android.koltinx_serialization_scale.binary.BinaryScale
import io.novasama.substrate_sdk_android.koltinx_serialization_scale.binary.decodeFromByteArray
import io.novasama.substrate_sdk_android.koltinx_serialization_scale.binary.encodeToByteArray
import io.paritytech.polkadotapp.common.domain.model.AccountId
import io.paritytech.polkadotapp.common.domain.model.toDataByteArray
import io.paritytech.polkadotapp.common.domain.privacy.SayLoPrivacy
import io.paritytech.polkadotapp.feature_chats_api.domain.extension.CreateRoomRequest
import io.paritytech.polkadotapp.feature_chats_api.domain.interactors.ApplyRemoteChatMessageUseCase.MessageForSync
import io.paritytech.polkadotapp.feature_chats_api.domain.interactors.ApplyRemoteChatMessageUseCase.MessagePageForSync
import io.paritytech.polkadotapp.feature_chats_api.domain.interactors.ChatBackupContentUseCase
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatId
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessage
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageOrigin
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageSyncCursor
import io.paritytech.polkadotapp.feature_chats_api.domain.model.SyncedMessagePlacement
import io.paritytech.polkadotapp.feature_chats_api.domain.model.privacyKey
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.AlwaysFailCustomContentDecoder
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ChatMessageRepository
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ChatRoomRepository
import io.paritytech.polkadotapp.feature_chats_impl.domain.ChatEngine
import io.paritytech.polkadotapp.feature_chats_impl.domain.ChatMessagePlacement
import io.paritytech.polkadotapp.feature_chats_impl.domain.ChatMessageSaveConflictStrategy
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.SayLoGroup
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.SayLoGroupPolls
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.SayLoGroupStore
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.SayLoGroupsExtension
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.SayLoPoll
import io.paritytech.polkadotapp.feature_chats_impl.domain.interactors.RealApplyRemoteChatMessageUseCase
import io.paritytech.polkadotapp.feature_chats_impl.domain.lifecycle.SayLoMessageLifecycle
import io.paritytech.polkadotapp.feature_chats_impl.domain.profile.SayLoNicknameStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlin.time.Instant
import javax.inject.Inject

private val EVERYTHING = Instant.fromEpochMilliseconds(0)
private const val GROUP_PAGE_SIZE = 200

class RealChatBackupContentUseCase @Inject constructor(
    private val messages: RealApplyRemoteChatMessageUseCase,
    private val chatMessageRepository: ChatMessageRepository,
    private val chatRoomRepository: ChatRoomRepository,
    private val chatEngine: ChatEngine,
    private val lifecycle: SayLoMessageLifecycle,
    private val nicknames: SayLoNicknameStore,
    private val groups: SayLoGroupStore,
    private val polls: SayLoGroupPolls,
    private val privacy: SayLoPrivacy,
) : ChatBackupContentUseCase {
    override fun isChatIncluded(contactAccountId: AccountId, includeHidden: Boolean): Boolean {
        return isIncluded(ChatId.fromContact(contactAccountId).privacyKey(), includeHidden)
    }

    override suspend fun getMessagePage(after: ChatMessageSyncCursor?, limit: Int, includeHidden: Boolean): MessagePageForSync {
        return messages.getMessagePage(updatedAfter = EVERYTHING, updatedUpTo = null, after = after, limit = limit) { message ->
            isIncluded(message.chatId.privacyKey(), includeHidden) && !lifecycle.isTransient(message.id)
        }
    }

    override suspend fun restoreMessage(message: MessageForSync, placement: SyncedMessagePlacement) {
        messages.applyIfMissing(message, placement)
    }

    override fun exportLocalState(includeHidden: Boolean): Flow<ByteArray> = flow {
        emit(exportProfile(includeHidden).encode())

        groups.observe().value.values
            .filter { !it.left && isIncluded(chatKeyOf(it), includeHidden) }
            .forEach { group ->
                emit(group.toBackup().encode())
                exportGroupMessages(group).chunked(GROUP_PAGE_SIZE).forEach { page ->
                    emit(ChatBackupLocalState.GroupMessages(group.groupId, page).encode())
                }
            }
    }

    override suspend fun importLocalState(record: ByteArray) {
        when (val state = BinaryScale.decodeFromByteArray<ChatBackupLocalState>(record)) {
            is ChatBackupLocalState.Profile -> importProfile(state)
            is ChatBackupLocalState.Group -> importGroup(state)
            is ChatBackupLocalState.GroupMessages -> importGroupMessages(state)
        }
    }

    private fun isIncluded(chatKey: String, includeHidden: Boolean): Boolean {
        return includeHidden || chatKey !in privacy.hiddenChats.value
    }

    private suspend fun exportProfile(includeHidden: Boolean) = ChatBackupLocalState.Profile(
        myNickname = nicknames.observeMyNickname().first().orEmpty(),
        contactNicknames = nicknames.observeContactNicknames().value
            .filterKeys { isChatIncluded(it.fromHex().toDataByteArray(), includeHidden) }
            .map { (accountId, nickname) -> BackupContactNickname(accountId, nickname) },
        timers = lifecycle.observeTimers().value
            .filterKeys { isIncluded(it, includeHidden) }
            .map { (chatKey, seconds) -> BackupTimer(chatKey, seconds.toUInt()) },
        hiddenChats = if (includeHidden) privacy.hiddenChats.value.toList() else emptyList(),
    )

    private suspend fun importProfile(state: ChatBackupLocalState.Profile) {
        if (nicknames.observeMyNickname().first() == null && state.myNickname.isNotEmpty()) {
            nicknames.setMyNickname(state.myNickname)
        }
        state.contactNicknames.forEach { saved ->
            val accountId = saved.accountId.fromHex().toDataByteArray()
            if (nicknames.nicknameOf(accountId) == null) nicknames.onNicknameReceived(accountId, saved.nickname)
        }
        state.timers.forEach { lifecycle.restoreTimer(it.chatKey, it.seconds.toInt()) }

        // Without the hidden-chats PIN nothing could ever show them again, so then they come back visible.
        if (privacy.settings.value.hasHiddenPin) state.hiddenChats.forEach { privacy.setHidden(it, true) }
    }

    private fun SayLoGroup.toBackup() = ChatBackupLocalState.Group(
        groupId = groupId,
        name = name,
        // Kept last: that is how a group without a written owner tells who it is.
        members = (members - setOfNotNull(owner)).toList() + listOfNotNull(owner),
        ready = ready.toList(),
        polls = polls.ofGroup(groupId).map { poll ->
            BackupPoll(
                pollId = poll.pollId,
                localMessageId = poll.localMessageId,
                question = poll.question,
                options = poll.options,
                votes = poll.votes.map { (voter, option) -> BackupVote(voter, option.toUInt()) },
            )
        },
    )

    private suspend fun importGroup(state: ChatBackupLocalState.Group) {
        // A group this phone knows is newer than the backup, a left one included.
        if (groups.get(state.groupId) != null) return

        groups.put(
            SayLoGroup.new(
                groupId = state.groupId,
                name = state.name,
                description = null,
                members = state.members,
                ready = state.ready.toSet(),
                owner = SayLoGroup.ownerOfOldGroup(state.members),
                revision = 0,
            )
        )
        chatRoomRepository.createRoom(
            CreateRoomRequest(chatId = SayLoGroupsExtension.chatIdFor(state.groupId), name = state.name, icon = null)
        )
        state.polls.forEach { poll ->
            polls.put(
                SayLoPoll(
                    groupId = state.groupId,
                    pollId = poll.pollId,
                    localMessageId = poll.localMessageId,
                    question = poll.question,
                    options = poll.options,
                    votes = poll.votes.associate { it.voter to it.option.toInt() },
                )
            )
        }
    }

    private suspend fun exportGroupMessages(group: SayLoGroup): List<BackupGroupMessage> {
        val chatId = SayLoGroupsExtension.chatIdFor(group.groupId)

        return chatMessageRepository.getMessages(chatId, AlwaysFailCustomContentDecoder()).mapNotNull { message ->
            val text = (message.content as? ChatMessage.Content.Text)?.text ?: return@mapNotNull null
            if (lifecycle.isTransient(message.id)) return@mapNotNull null

            BackupGroupMessage(
                id = message.id,
                author = (message.origin as? ChatMessageOrigin.Contact)?.contactAccountId?.toString().orEmpty(),
                text = text,
                timestamp = message.timestamp.toULong(),
                status = message.status.name,
                replyTo = message.replyToMessageId.orEmpty(),
            )
        }
    }

    private suspend fun importGroupMessages(state: ChatBackupLocalState.GroupMessages) {
        if (groups.get(state.groupId)?.left != false) return
        val known = chatMessageRepository.getMessageStatuses(state.messages.map { it.id }).keys

        state.messages.filter { it.id !in known }.forEach { saved ->
            chatEngine.saveMessage(
                saved.toMessage(SayLoGroupsExtension.chatIdFor(state.groupId)),
                onConflict = ChatMessageSaveConflictStrategy.IGNORE,
                placement = ChatMessagePlacement.ByTimestamp,
                isFromSync = true,
            )
        }
    }

    private fun BackupGroupMessage.toMessage(chatId: ChatId) = ChatMessage(
        id = id,
        chatId = chatId,
        timestamp = timestamp.toLong(),
        origin = if (author.isEmpty()) ChatMessageOrigin.User else ChatMessageOrigin.Contact(author.fromHex().toDataByteArray()),
        content = ChatMessage.Content.Text(text),
        status = ChatMessage.Status.entries.firstOrNull { it.name == status } ?: ChatMessage.Status.IS_READ,
        sortOrder = null,
        replyToMessageId = replyTo.takeIf { it.isNotEmpty() },
    )

    private fun chatKeyOf(group: SayLoGroup): String = SayLoGroupsExtension.chatIdFor(group.groupId).privacyKey()

    private fun ChatBackupLocalState.encode(): ByteArray = BinaryScale.encodeToByteArray<ChatBackupLocalState>(this)
}
