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
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageReaction
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageReactionContent
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageSyncCursor
import io.paritytech.polkadotapp.feature_chats_api.domain.model.MessageRevision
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
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.hasAuthorLine
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.invite.SayLoGroupInvites
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.withoutAuthorLine
import io.paritytech.polkadotapp.feature_chats_impl.domain.interactors.RealApplyRemoteChatMessageUseCase
import io.paritytech.polkadotapp.feature_chats_impl.domain.lifecycle.SayLoMessageLifecycle
import io.paritytech.polkadotapp.feature_chats_impl.domain.pinned.SayLoPinnedChats
import io.paritytech.polkadotapp.feature_chats_impl.domain.profile.SayLoMessageMeta
import io.paritytech.polkadotapp.feature_chats_impl.domain.profile.SayLoNicknameStore
import io.paritytech.polkadotapp.feature_chats_impl.domain.profile.SayLoPhotoLink
import io.paritytech.polkadotapp.feature_chats_impl.domain.scheduled.SayLoScheduledMessages
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import java.util.concurrent.ConcurrentHashMap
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
    private val invites: SayLoGroupInvites,
    private val pinnedChats: SayLoPinnedChats,
    private val scheduledMessages: SayLoScheduledMessages,
) : ChatBackupContentUseCase {
    /** A group this phone already had is newer than the backup, so only these take their details from it. */
    private val restoredGroups = ConcurrentHashMap.newKeySet<String>()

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
                emit(group.detailsToBackup().encode())

                val (texts, captions) = exportGroupMessages(group)
                texts.chunked(GROUP_PAGE_SIZE).forEach { emit(ChatBackupLocalState.GroupMessages(group.groupId, it).encode()) }
                captions.chunked(GROUP_PAGE_SIZE).forEach { emit(ChatBackupLocalState.GroupCaptions(group.groupId, it).encode()) }

                val exportedIds = (texts + captions).map { it.id }.toSet()
                exportGroupReactions(group, exportedIds).chunked(GROUP_PAGE_SIZE)
                    .forEach { emit(ChatBackupLocalState.GroupReactions(group.groupId, it).encode()) }
            }

        emit(exportExtras(includeHidden).encode())
    }

    override suspend fun importLocalState(record: ByteArray) {
        when (val state = BinaryScale.decodeFromByteArray<ChatBackupLocalState>(record)) {
            is ChatBackupLocalState.Profile -> importProfile(state)
            is ChatBackupLocalState.Group -> importGroup(state)
            is ChatBackupLocalState.GroupMessages -> importGroupMessages(state.groupId, state.messages) { ChatMessage.Content.Text(it) }
            is ChatBackupLocalState.GroupDetails -> importGroupDetails(state)
            is ChatBackupLocalState.GroupCaptions -> importGroupMessages(state.groupId, state.messages) { ChatMessage.Content.RichText(it, emptyList()) }
            is ChatBackupLocalState.GroupReactions -> importGroupReactions(state)
            is ChatBackupLocalState.ChatExtras -> importExtras(state)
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
        restoredGroups += state.groupId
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

    private fun SayLoGroup.detailsToBackup() = ChatBackupLocalState.GroupDetails(
        groupId = groupId,
        description = description.orEmpty(),
        revision = revision.coerceAtLeast(0).toULong(),
        inviteToken = invites.tokenOf(groupId).orEmpty(),
        joinRequests = invites.observe().value.requests.filter { it.groupId == groupId }.map { it.member },
        declinedRequests = invites.observe().value.declined.filter { it.groupId == groupId }.map { it.member },
    )

    private fun importGroupDetails(state: ChatBackupLocalState.GroupDetails) {
        val group = groups.get(state.groupId)?.takeIf { it.groupId in restoredGroups && it.revision == 0L } ?: return

        groups.put(group.copy(description = state.description.ifEmpty { null }, revision = state.revision.toLong()))
        if (state.inviteToken.isNotEmpty()) {
            invites.restore(state.groupId, state.inviteToken, state.joinRequests, state.declinedRequests)
        }
    }

    /** Texts first, then captions. */
    private suspend fun exportGroupMessages(group: SayLoGroup): Pair<List<BackupGroupMessage>, List<BackupGroupMessage>> {
        val chatId = SayLoGroupsExtension.chatIdFor(group.groupId)
        val revisions = chatEngine.subscribeRevisions(chatId).first()

        val (texts, captions) = chatMessageRepository.getMessages(chatId, AlwaysFailCustomContentDecoder())
            .filter { it.content is ChatMessage.Content.Text || it.hasCaption() }
            .filterNot { lifecycle.isTransient(it.id) }
            .partition { it.content is ChatMessage.Content.Text }

        return texts.map { it.toBackup(revisions[it.id]) } to captions.map { it.toBackup(revisions[it.id]) }
    }

    private fun ChatMessage.hasCaption(): Boolean {
        if (content !is ChatMessage.Content.RichText) return false
        val caption = if (hasAuthorLine()) content.withoutAuthorLine() else content
        return caption.text()?.let(SayLoMessageMeta::strip)?.let(SayLoPhotoLink::strip).orEmpty().isNotBlank()
    }

    /** With the text as it was last edited: earlier ones are not in the backup. */
    private fun ChatMessage.toBackup(revision: MessageRevision?) = BackupGroupMessage(
        id = id,
        author = origin.toBackup(),
        text = (revision?.content?.text() ?: content.text()).orEmpty(),
        timestamp = timestamp.toULong(),
        status = status.name,
        replyTo = replyToMessageId.orEmpty(),
    )

    private fun ChatMessage.Content.text(): String? = when (this) {
        is ChatMessage.Content.Text -> text
        is ChatMessage.Content.RichText -> text
        else -> null
    }

    private fun ChatMessageOrigin.toBackup(): String = (this as? ChatMessageOrigin.Contact)?.contactAccountId?.toString().orEmpty()

    private fun originOf(author: String): ChatMessageOrigin =
        if (author.isEmpty()) ChatMessageOrigin.User else ChatMessageOrigin.Contact(author.fromHex().toDataByteArray())

    private suspend fun exportGroupReactions(group: SayLoGroup, messageIds: Set<String>): List<BackupReaction> =
        chatMessageRepository.subscribeReactions(SayLoGroupsExtension.chatIdFor(group.groupId)).first()
            .filter { it.messageId in messageIds }
            .map { BackupReaction(it.messageId, it.content.emoji, it.origin.toBackup(), it.timestamp.toULong()) }

    private suspend fun importGroupReactions(state: ChatBackupLocalState.GroupReactions) {
        if (state.groupId !in restoredGroups) return
        val known = chatMessageRepository.getMessageStatuses(state.reactions.map { it.messageId }.distinct()).keys

        state.reactions.filter { it.messageId in known }.forEach { saved ->
            val reaction = ChatMessageReaction(
                messageId = saved.messageId,
                content = ChatMessageReactionContent(saved.emoji),
                origin = originOf(saved.author),
                timestamp = saved.timestamp.toLong(),
            )
            chatMessageRepository.addReaction(reaction, SayLoGroupsExtension.chatIdFor(state.groupId))
        }
    }

    private fun exportExtras(includeHidden: Boolean) = ChatBackupLocalState.ChatExtras(
        pinnedChats = pinnedChats.observe().value.filter { isIncluded(it, includeHidden) },
        scheduledMessages = scheduledMessages.due(Long.MAX_VALUE)
            .map { it to scheduledMessages.chatIdOf(it).privacyKey() }
            .filter { (_, chatKey) -> isIncluded(chatKey, includeHidden) }
            .map { (message, chatKey) -> BackupScheduledMessage(chatKey, message.text, message.sendAt.toULong(), message.replyTo.orEmpty()) },
    )

    private fun importExtras(state: ChatBackupLocalState.ChatExtras) {
        // The last one pinned comes first.
        if (pinnedChats.observe().value.isEmpty()) state.pinnedChats.reversed().forEach { pinnedChats.pin(chatIdOf(it)) }

        val now = System.currentTimeMillis()
        state.scheduledMessages.filter { it.sendAt.toLong() > now }.forEach { saved ->
            val chatId = chatIdOf(saved.chatKey)
            val isKnown = scheduledMessages.of(chatId).any { it.text == saved.text && it.sendAt == saved.sendAt.toLong() }
            if (!isKnown) scheduledMessages.schedule(chatId, saved.text, saved.sendAt.toLong(), saved.replyTo.ifEmpty { null })
        }
    }

    private fun chatIdOf(chatKey: String): ChatId = ChatId.fromRawValue(chatKey.fromHex())

    private suspend fun importGroupMessages(
        groupId: String,
        messages: List<BackupGroupMessage>,
        contentOf: (text: String) -> ChatMessage.Content,
    ) {
        if (groups.get(groupId)?.left != false) return
        val known = chatMessageRepository.getMessageStatuses(messages.map { it.id }).keys

        messages.filter { it.id !in known }.forEach { saved ->
            chatEngine.saveMessage(
                saved.toMessage(SayLoGroupsExtension.chatIdFor(groupId), contentOf(saved.text)),
                onConflict = ChatMessageSaveConflictStrategy.IGNORE,
                placement = ChatMessagePlacement.ByTimestamp,
                isFromSync = true,
            )
        }
    }

    private fun BackupGroupMessage.toMessage(chatId: ChatId, content: ChatMessage.Content) = ChatMessage(
        id = id,
        chatId = chatId,
        timestamp = timestamp.toLong(),
        origin = originOf(author),
        content = content,
        status = ChatMessage.Status.entries.firstOrNull { it.name == status } ?: ChatMessage.Status.IS_READ,
        sortOrder = null,
        replyToMessageId = replyTo.takeIf { it.isNotEmpty() },
    )

    private fun chatKeyOf(group: SayLoGroup): String = SayLoGroupsExtension.chatIdFor(group.groupId).privacyKey()

    private fun ChatBackupLocalState.encode(): ByteArray = BinaryScale.encodeToByteArray<ChatBackupLocalState>(this)
}
