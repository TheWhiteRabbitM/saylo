package io.paritytech.polkadotapp.feature_chats_impl.domain.groups

import io.paritytech.polkadotapp.common.R as RCommon
import dagger.hilt.android.qualifiers.ApplicationContext
import android.content.Context
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageReactionContent
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageReaction
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ChatMessageRepository
import io.paritytech.polkadotapp.feature_chats_impl.domain.profile.SayLoNicknameStore
import dagger.Lazy
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.AlwaysFailCustomContentDecoder
import io.paritytech.polkadotapp.feature_chats_impl.domain.lifecycle.SayLoMessageDeletion
import io.paritytech.polkadotapp.feature_chats_impl.domain.lifecycle.SayLoMessageLifecycle
import io.paritytech.polkadotapp.feature_chats_impl.domain.lifecycle.isWaitingForDelivery
import io.paritytech.polkadotapp.common.domain.model.AccountId
import io.paritytech.polkadotapp.common.domain.model.hexToDataByteArray
import io.paritytech.polkadotapp.common.utils.flatMap
import io.paritytech.polkadotapp.common.utils.runCancellableCatching
import io.paritytech.polkadotapp.feature_chats_api.domain.model.isUser
import io.paritytech.polkadotapp.feature_account_api.data.repository.AccountRepository
import io.paritytech.polkadotapp.feature_chats_api.domain.extension.CreateRoomRequest
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatId
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessage
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageOrigin
import io.paritytech.polkadotapp.feature_chats_api.domain.model.Contact
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ChatRoomRepository
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ContactsRepository
import io.paritytech.polkadotapp.feature_chats_impl.domain.ChatEngine
import io.paritytech.polkadotapp.feature_chats_impl.domain.ChatMessageSaveConflictStrategy
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Client-side groups over the existing 1:1 sessions: every group event is sent as a hidden
 * envelope to each member we have a chat with, and received envelopes are copied into a local
 * group room. Only members whose client has answered (see [SayLoGroup.ready]) receive messages,
 * so contacts on apps without group support get a single readable invite and nothing more.
 */
@Singleton
class SayLoGroupService @Inject constructor(
    @ApplicationContext private val context: Context,
    private val chatEngineLazy: Lazy<ChatEngine>,
    private val chatRoomRepository: ChatRoomRepository,
    private val contactsRepository: ContactsRepository,
    private val accountRepository: AccountRepository,
    private val store: SayLoGroupStore,
    private val nicknameStore: SayLoNicknameStore,
    private val polls: SayLoGroupPolls,
    private val chatMessageRepository: ChatMessageRepository,
    private val messageDeletion: SayLoMessageDeletion,
    private val messageLifecycle: SayLoMessageLifecycle,
) {
    private val mutex = Mutex()
    private val chatEngine: ChatEngine get() = chatEngineLazy.get()

    suspend fun createGroup(name: String, memberAccountIds: List<AccountId>): Result<ChatId> = runCatching {
        val me = myId()
        val groupId = randomGroupId()
        val members = (memberAccountIds.map { it.hex() } + me).toSet()
        val group = SayLoGroup(groupId = groupId, name = name.trim(), members = members, ready = emptySet(), left = false, pending = emptyMap())
        store.put(group)
        ensureRoom(group)

        val invite = envelope(SayLoGroupEnvelope.Type.INVITE, group)
        memberAccountIds.forEach { sendEnvelope(it, invite, inviteLine(group)) }

        SayLoGroupsExtension.chatIdFor(groupId)
    }

    suspend fun sendText(groupChatId: ChatId, text: String, replyToMessageId: String?): Result<Unit> = runCatching {
        val groupId = SayLoGroupsExtension.groupIdOf(groupChatId) ?: error("Not a group chat")
        val group = store.get(groupId)?.takeIf { !it.left } ?: error("Unknown group $groupId")

        val local = chatEngine.sendUserMessage(
            chatId = groupChatId,
            content = ChatMessage.Content.Text(text),
            replyToMessageId = replyToMessageId,
        )
        val message = SayLoGroupEnvelope(
            type = SayLoGroupEnvelope.Type.MESSAGE,
            groupId = groupId,
            name = group.name,
            members = group.members.toList(),
            messageId = local.id,
            text = text,
            replyTo = replyToMessageId?.removePrefix("$groupId:"),
        )
        broadcast(group, message, text)
    }

    suspend fun sendEdit(groupChatId: ChatId, localMessageId: String, newText: String): Result<Unit> = runCatching {
        val groupId = SayLoGroupsExtension.groupIdOf(groupChatId) ?: error("Not a group chat")
        val group = store.get(groupId)?.takeIf { !it.left } ?: error("Unknown group $groupId")
        broadcast(group, envelope(SayLoGroupEnvelope.Type.EDIT, group, messageId = localMessageId, text = newText), "")
    }

    suspend fun deleteForMe(groupChatId: ChatId, localMessageId: String): Result<Unit> = runCancellableCatching {
        val groupId = SayLoGroupsExtension.groupIdOf(groupChatId) ?: error("Not a group chat")
        val message = chatEngine.findMessage(groupChatId, localMessageId) ?: return@runCancellableCatching
        val author = (message.origin as? ChatMessageOrigin.Contact)?.contactAccountId
        deleteEnvelopes(groupId, localMessageId.removePrefix("$groupId:"), author) { !it.isWaitingForDelivery() }
    }.flatMap { messageDeletion.deleteForMe(groupChatId, localMessageId) }

    /** Every group message also sits in the 1:1 chats it travelled through, so its text must go from there too. */
    private suspend fun deleteEnvelopes(
        groupId: String,
        messageId: String,
        author: AccountId?,
        shouldDelete: (ChatMessage) -> Boolean,
    ) {
        val carriers = if (author != null) listOf(author) else contactsRepository.getContacts().map { it.accountId }
        val copies = carriers
            .flatMap { chatMessageRepository.getMessages(ChatId.fromContact(it), AlwaysFailCustomContentDecoder()) }
            .filter { it.origin.isUser() == (author == null) && it.carriesTextOf(groupId, messageId) }
            .filter(shouldDelete)
        messageLifecycle.deleteNow(copies)
    }

    private fun ChatMessage.carriesTextOf(groupId: String, messageId: String): Boolean {
        val envelope = (content as? ChatMessage.Content.Text)?.text?.let(SayLoGroupEnvelope::parse) ?: return false
        return envelope.groupId == groupId && envelope.messageId == messageId && envelope.type in TEXT_CARRIERS
    }

    suspend fun deleteForEveryone(groupChatId: ChatId, localMessageId: String): Result<Unit> = runCancellableCatching {
        val groupId = SayLoGroupsExtension.groupIdOf(groupChatId) ?: error("Not a group chat")
        val group = store.get(groupId)?.takeIf { !it.left } ?: error("Unknown group $groupId")
        broadcast(group, envelope(SayLoGroupEnvelope.Type.DELETE, group, messageId = localMessageId), "")
        deleteEnvelopes(groupId, localMessageId, author = null) { true }
    }.flatMap { messageDeletion.deleteForMe(groupChatId, localMessageId) }

    suspend fun createPoll(groupChatId: ChatId, question: String, options: List<String>): Result<Unit> = runCatching {
        val groupId = SayLoGroupsExtension.groupIdOf(groupChatId) ?: error("Not a group chat")
        val group = store.get(groupId)?.takeIf { !it.left } ?: error("Unknown group $groupId")
        val cleanOptions = options.map { it.trim() }.filter { it.isNotEmpty() }.take(10)
        require(question.isNotBlank() && cleanOptions.size >= 2)

        val draft = SayLoPoll(groupId, "", "", question.trim(), cleanOptions, emptyMap())
        val local = chatEngine.sendUserMessage(chatId = groupChatId, content = ChatMessage.Content.Text(polls.render(draft)))
        val poll = SayLoPoll(groupId, local.id, local.id, draft.question, cleanOptions, emptyMap())
        polls.put(poll)

        val envelope = SayLoGroupEnvelope(
            type = SayLoGroupEnvelope.Type.POLL,
            groupId = groupId,
            name = group.name,
            members = group.members.toList(),
            messageId = poll.pollId,
            text = poll.question,
            options = cleanOptions,
        )
        broadcast(group, envelope, poll.question)
    }

    fun isPoll(localMessageId: String): Boolean = polls.byLocalMessage(localMessageId) != null

    suspend fun vote(groupChatId: ChatId, pollLocalMessageId: String, optionIndex: Int): Result<Unit> = runCatching {
        val groupId = SayLoGroupsExtension.groupIdOf(groupChatId) ?: error("Not a group chat")
        val group = store.get(groupId)?.takeIf { !it.left } ?: error("Unknown group $groupId")
        val poll = polls.byLocalMessage(pollLocalMessageId) ?: error("Unknown poll")
        val updated = polls.withVote(poll, myId(), optionIndex) ?: error("No such option")
        polls.put(updated)
        rerender(groupChatId, updated)

        val envelope = envelope(SayLoGroupEnvelope.Type.VOTE, group, messageId = poll.pollId, text = optionIndex.toString())
        broadcast(group, envelope, "")
    }

    suspend fun sendReaction(groupChatId: ChatId, localMessageId: String, emoji: String, added: Boolean): Result<Unit> = runCatching {
        val groupId = SayLoGroupsExtension.groupIdOf(groupChatId) ?: error("Not a group chat")
        val group = store.get(groupId)?.takeIf { !it.left } ?: error("Unknown group $groupId")
        val type = if (added) SayLoGroupEnvelope.Type.REACT else SayLoGroupEnvelope.Type.UNREACT
        val envelope = envelope(type, group, messageId = localMessageId.removePrefix("$groupId:"), text = emoji)
        broadcast(group, envelope, "")
    }

    /** Received polls start with the author's name line, which is kept when the tally changes. */
    private suspend fun rerender(groupChatId: ChatId, poll: SayLoPoll) {
        val message = chatEngine.findMessage(groupChatId, poll.localMessageId) ?: return
        val authorLine = if (message.origin is ChatMessageOrigin.User) {
            ""
        } else {
            (message.content as? ChatMessage.Content.Text)?.text?.substringBefore('\n')?.plus("\n").orEmpty()
        }
        chatEngine.updateMessageContent(groupChatId, message.id, ChatMessage.Content.Text(authorLine + polls.render(poll)))
    }

    /** A message key from another member is either one of our own local ids or "<group>:<their id>". */
    private suspend fun localIdFor(groupChatId: ChatId, groupId: String, key: String): String? {
        return listOf(key, "$groupId:$key").firstOrNull { chatEngine.findMessage(groupChatId, it) != null }
    }

    suspend fun leaveGroup(groupChatId: ChatId): Result<Unit> = runCatching {
        val groupId = SayLoGroupsExtension.groupIdOf(groupChatId) ?: error("Not a group chat")
        val group = store.get(groupId) ?: return@runCatching
        val leave = envelope(SayLoGroupEnvelope.Type.LEAVE, group)
        recipients(group).forEach { sendEnvelope(it, leave, "") }
        store.put(group.copy(left = true))
        chatRoomRepository.deleteRoom(groupChatId)
    }

    suspend fun onEnvelopeReceived(sender: Contact, received: ChatMessage, envelope: SayLoGroupEnvelope) = mutex.withLock {
        runCatching { handle(sender, received, envelope) }
            .onFailure { Timber.w(it, "SayLo group envelope from ${sender.accountId} dropped") }
    }

    private suspend fun handle(sender: Contact, received: ChatMessage, envelope: SayLoGroupEnvelope) {
        val senderId = sender.accountId.hex()
        val known = store.get(envelope.groupId)

        when (envelope.type) {
            SayLoGroupEnvelope.Type.INVITE,
            SayLoGroupEnvelope.Type.JOIN -> {
                if (known?.left == true) return
                if (known != null) {
                    if (senderId in known.members) markReady(known, sender.accountId)
                    return
                }

                // A JOIN can overtake the creator's INVITE when there are 3+ members, so both may introduce a group.
                if (senderId !in envelope.members) return
                if (ourIdFor(sender) !in envelope.members && myId() !in envelope.members) return

                val group = SayLoGroup(
                    groupId = envelope.groupId,
                    name = envelope.name,
                    members = envelope.members.toSet(),
                    ready = setOf(senderId),
                    left = false,
                    pending = emptyMap(),
                )
                store.put(group)
                ensureRoom(group)

                val join = envelope(SayLoGroupEnvelope.Type.JOIN, group)
                reachable(group).forEach { sendEnvelope(it, join, "") }
            }

            SayLoGroupEnvelope.Type.MESSAGE -> {
                if (known == null || known.left || senderId !in known.members) return
                val text = envelope.text ?: return
                val messageId = envelope.messageId ?: return
                markReady(known, sender.accountId)
                ensureRoom(known)

                val chatId = SayLoGroupsExtension.chatIdFor(envelope.groupId)
                val senderName = nicknameStore.nicknameOf(sender.accountId) ?: sender.username ?: senderId.take(10)
                val copy = ChatMessage.new(
                    messageId = "${envelope.groupId}:$messageId",
                    chatId = chatId,
                    content = ChatMessage.Content.Text("$senderName\n$text"),
                    origin = ChatMessageOrigin.Contact(sender.accountId),
                    status = ChatMessage.Status.NEW,
                    replyToMessageId = envelope.replyTo?.let { localIdFor(chatId, envelope.groupId, it) },
                )
                chatEngine.saveMessage(copy, onConflict = ChatMessageSaveConflictStrategy.IGNORE)
            }

            SayLoGroupEnvelope.Type.POLL -> {
                if (known == null || known.left || senderId !in known.members) return
                val pollId = envelope.messageId ?: return
                val question = envelope.text ?: return
                if (envelope.options.size < 2 || polls.byPollId(known.groupId, pollId) != null) return
                ensureRoom(known)

                val chatId = SayLoGroupsExtension.chatIdFor(known.groupId)
                val poll = SayLoPoll(known.groupId, pollId, "${known.groupId}:$pollId", question, envelope.options, emptyMap())
                polls.put(poll)
                val senderName = nicknameStore.nicknameOf(sender.accountId) ?: sender.username ?: senderId.take(10)
                chatEngine.saveMessage(
                    ChatMessage.new(
                        messageId = poll.localMessageId,
                        chatId = chatId,
                        content = ChatMessage.Content.Text("$senderName\n" + polls.render(poll)),
                        origin = ChatMessageOrigin.Contact(sender.accountId),
                        status = ChatMessage.Status.NEW,
                    ),
                    onConflict = ChatMessageSaveConflictStrategy.IGNORE,
                )
            }

            SayLoGroupEnvelope.Type.VOTE -> {
                if (known == null || known.left || senderId !in known.members) return
                val poll = envelope.messageId?.let { polls.byPollId(known.groupId, it) } ?: return
                val updated = envelope.text?.toIntOrNull()?.let { polls.withVote(poll, senderId, it) } ?: return
                polls.put(updated)
                rerender(SayLoGroupsExtension.chatIdFor(known.groupId), updated)
            }

            SayLoGroupEnvelope.Type.REACT,
            SayLoGroupEnvelope.Type.UNREACT -> {
                if (known == null || known.left || senderId !in known.members) return
                val emoji = envelope.text?.take(16) ?: return
                val chatId = SayLoGroupsExtension.chatIdFor(known.groupId)
                val localId = envelope.messageId?.let { localIdFor(chatId, known.groupId, it) } ?: return
                val reaction = ChatMessageReaction(
                    messageId = localId,
                    content = ChatMessageReactionContent(emoji),
                    origin = ChatMessageOrigin.Contact(sender.accountId),
                    timestamp = System.currentTimeMillis(),
                )
                if (envelope.type == SayLoGroupEnvelope.Type.REACT) {
                    chatMessageRepository.addReaction(reaction, chatId)
                } else {
                    chatMessageRepository.removeMessageReaction(reaction, chatId)
                }
            }

            SayLoGroupEnvelope.Type.EDIT -> {
                if (known == null || known.left || senderId !in known.members) return
                val text = envelope.text ?: return
                val chatId = SayLoGroupsExtension.chatIdFor(known.groupId)
                val copyId = "${known.groupId}:${envelope.messageId ?: return}"
                val copy = chatEngine.findMessage(chatId, copyId) ?: return
                if ((copy.origin as? ChatMessageOrigin.Contact)?.contactAccountId?.hex() != senderId) return
                val senderName = nicknameStore.nicknameOf(sender.accountId) ?: sender.username ?: senderId.take(10)
                chatEngine.updateMessageContent(chatId, copyId, ChatMessage.Content.Text("$senderName\n$text"))
            }

            SayLoGroupEnvelope.Type.DELETE -> {
                if (known == null || known.left || senderId !in known.members) return
                val messageId = envelope.messageId ?: return
                messageDeletion.onDeletionReceived(
                    chatId = SayLoGroupsExtension.chatIdFor(known.groupId),
                    messageId = "${known.groupId}:$messageId",
                    editor = ChatMessageOrigin.Contact(sender.accountId),
                )
                deleteEnvelopes(known.groupId, messageId, sender.accountId) { true }
            }

            SayLoGroupEnvelope.Type.LEAVE -> {
                if (known == null || senderId !in known.members) return
                store.put(known.copy(members = known.members - senderId, ready = known.ready - senderId, pending = known.pending - senderId))
            }
        }
    }

    private suspend fun ensureRoom(group: SayLoGroup) {
        chatRoomRepository.createRoom(
            CreateRoomRequest(chatId = SayLoGroupsExtension.chatIdFor(group.groupId), name = group.name, icon = null)
        )
    }

    /** Members we can reach directly: everyone in the group we have a 1:1 chat with, except us. */
    private suspend fun reachable(group: SayLoGroup): List<AccountId> {
        val me = myId()
        val contacts = contactsRepository.getContacts().associateBy { it.accountId.hex() }
        return group.members.filter { it != me }.mapNotNull { contacts[it]?.accountId }
    }

    private suspend fun recipients(group: SayLoGroup): List<AccountId> {
        return reachable(group).filter { it.hex() in group.ready }
    }

    private suspend fun sendEnvelope(to: AccountId, envelope: SayLoGroupEnvelope, humanLine: String) {
        sendWire(to, envelope.toWireText(humanLine))
    }

    private suspend fun sendWire(to: AccountId, wireText: String) {
        runCatching {
            chatEngine.sendUserMessage(chatId = ChatId.fromContact(to), content = ChatMessage.Content.Text(wireText))
        }.onFailure { Timber.w(it, "SayLo group envelope to $to not queued") }
    }

    /** Members who answered get it now; the others get it as soon as they join, instead of never. */
    private suspend fun broadcast(group: SayLoGroup, envelope: SayLoGroupEnvelope, humanLine: String) {
        val wire = envelope.toWireText(humanLine)
        val (ready, waiting) = reachable(group).partition { it.hex() in group.ready }
        ready.forEach { sendWire(it, wire) }
        if (waiting.isEmpty()) return
        mutex.withLock {
            val current = store.get(group.groupId) ?: return@withLock
            val pending = current.pending.toMutableMap()
            waiting.forEach { member ->
                val key = member.hex()
                if (key in current.ready) sendWire(member, wire) else pending[key] = (pending[key].orEmpty() + wire).takeLast(MAX_PENDING)
            }
            store.put(current.copy(pending = pending))
        }
    }

    private suspend fun markReady(group: SayLoGroup, member: AccountId) {
        val key = member.hex()
        if (key in group.ready && key !in group.pending) return
        val queued = group.pending[key].orEmpty()
        store.put(group.copy(ready = group.ready + key, pending = group.pending - key))
        queued.forEach { sendWire(member, it) }
    }

    private fun envelope(
        type: SayLoGroupEnvelope.Type,
        group: SayLoGroup,
        messageId: String? = null,
        text: String? = null,
    ) = SayLoGroupEnvelope(
        type = type,
        groupId = group.groupId,
        name = group.name,
        members = group.members.toList(),
        messageId = messageId,
        text = text,
    )

    private fun inviteLine(group: SayLoGroup) = context.getString(RCommon.string.saylo_group_invite_line, group.name)

    private suspend fun myId(): String = accountRepository.getWalletAccount().defaultAccountId().hex()

    private suspend fun ourIdFor(contact: Contact): String {
        val account = accountRepository.getAccountById(contact.ourMetaAccountId) ?: accountRepository.getWalletAccount()
        return account.defaultAccountId().hex()
    }

    private fun randomGroupId(): String {
        val bytes = ByteArray(16).also { SecureRandom().nextBytes(it) }
        return bytes.joinToString("") { "%02x".format(it) }
    }
}

internal fun AccountId.hex(): String = toString().lowercase()

internal fun String.toAccountId(): AccountId = hexToDataByteArray()

private const val MAX_PENDING = 100

private val TEXT_CARRIERS = setOf(SayLoGroupEnvelope.Type.MESSAGE, SayLoGroupEnvelope.Type.EDIT, SayLoGroupEnvelope.Type.POLL)
