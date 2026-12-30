package io.paritytech.polkadotapp.feature_chats_impl.domain.groups

import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.invite.SayLoAskedGroup
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.invite.SayLoGroupInvite
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.invite.SayLoJoinRequest
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.invite.SayLoGroupLink
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.invite.SayLoGroupInvites
import io.paritytech.polkadotapp.common.R as RCommon
import dagger.hilt.android.qualifiers.ApplicationContext
import android.content.Context
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageReactionContent
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessageReaction
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ChatMessageRepository
import dagger.Lazy
import io.paritytech.polkadotapp.feature_chats_impl.domain.lifecycle.SayLoMessageDeletion
import io.paritytech.polkadotapp.feature_chats_impl.domain.lifecycle.SayLoMessageLifecycle
import io.paritytech.polkadotapp.feature_chats_impl.domain.lifecycle.isWaitingForDelivery
import io.paritytech.polkadotapp.common.domain.model.AccountId
import io.paritytech.polkadotapp.feature_chats_impl.domain.profile.SayLoMessageMeta
import io.paritytech.polkadotapp.feature_chats_impl.domain.hop.FileDownload
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.FileDownloadRepository
import io.paritytech.polkadotapp.feature_chats_impl.data.notifications.ChatPushNotificationHandler
import io.paritytech.polkadotapp.feature_chats_impl.data.hop.download.FileDownloadStarter
import io.paritytech.polkadotapp.feature_chats_api.domain.extension.RoomMetadata
import io.paritytech.polkadotapp.feature_chats_api.domain.model.Attachment
import io.paritytech.polkadotapp.common.domain.model.hexToDataByteArray
import io.paritytech.polkadotapp.common.utils.flatMap
import io.paritytech.polkadotapp.common.utils.logFailure
import io.paritytech.polkadotapp.common.utils.runCancellableCatching
import io.paritytech.polkadotapp.feature_chats_api.domain.model.SAYLO_GROUP_MARKER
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
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import java.security.SecureRandom
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Client-side groups over the existing 1:1 sessions: every group event is sent as a hidden envelope to each member
 * we have a chat with, and received envelopes are copied into a local group room. Members we have no chat with get it
 * through a member who does (see [SayLoGroupRoutes]), signed by its author. Only members whose client has answered
 * (see [SayLoGroup.ready]) receive messages, so contacts on apps without group support get a single readable invite.
 */
@Singleton
class SayLoGroupService @Inject internal constructor(
    @ApplicationContext private val context: Context,
    private val chatEngineLazy: Lazy<ChatEngine>,
    private val chatRoomRepository: ChatRoomRepository,
    private val contactsRepository: ContactsRepository,
    private val accountRepository: AccountRepository,
    private val store: SayLoGroupStore,
    private val names: SayLoGroupNames,
    private val signer: SayLoGroupSigner,
    private val polls: SayLoGroupPolls,
    private val chatMessageRepository: ChatMessageRepository,
    private val messageDeletion: SayLoMessageDeletion,
    private val messageLifecycle: SayLoMessageLifecycle,
    private val fileDownloadRepository: FileDownloadRepository,
    private val fileDownloadStarter: FileDownloadStarter,
    private val notifier: Lazy<ChatPushNotificationHandler>,
    private val invites: SayLoGroupInvites,
) {
    private val mutex = Mutex()
    private val chatEngine: ChatEngine get() = chatEngineLazy.get()

    suspend fun createGroup(name: String, memberAccountIds: List<AccountId>): Result<ChatId> = runCancellableCatching {
        require(memberAccountIds.size < SayLoGroupEnvelope.MAX_MEMBERS) { "Too many members" }

        val me = myId()
        val groupId = randomGroupId()
        val invited = memberAccountIds.map { it.hex() }.toSet()
        val group = SayLoGroup.new(
            groupId = groupId,
            name = name.trim(),
            description = null,
            members = invited + me,
            ready = emptySet(),
            owner = me,
            revision = nextRevision(0),
        )

        mutex.withLock {
            store.put(group)
            ensureRoom(group)
            invite(group, invited)
        }

        SayLoGroupsExtension.chatIdFor(groupId)
    }

    /** Only the owner can do this: everybody else ignores a change that doesn't come from them. */
    suspend fun changeGroup(groupId: String, name: String, added: Set<String>, removed: Set<String>): Result<Unit> = runCancellableCatching {
        mutex.withLock {
            val group = activeGroup(groupId)
            val me = myId()
            require(group.owner == me) { "Only the owner can change the group" }

            val members = group.members - (removed - me) + added
            require(members.size <= SayLoGroupEnvelope.MAX_MEMBERS) { "Too many members" }

            val changed = group.changedByOwner(name.trim().ifEmpty { group.name }, members, me, nextRevision(group.revision))
            store.put(changed)
            updateRoomName(group, changed)

            invite(changed, added - group.members)
            broadcast(changed, envelope(SayLoGroupEnvelope.Type.UPDATE, changed), "", recipients = group.members)
        }
    }

    /** Only the owner: sets or clears the group's description for everyone. */
    suspend fun setGroupDescription(groupId: String, description: String): Result<Unit> = runCancellableCatching {
        mutex.withLock {
            val group = activeGroup(groupId)
            require(group.owner == myId()) { "Only the owner can change the group" }

            val changed = group.copy(
                description = description.trim().take(MAX_DESCRIPTION),
                revision = nextRevision(group.revision),
            )
            store.put(changed)
            broadcast(changed, envelope(SayLoGroupEnvelope.Type.UPDATE, changed), "", recipients = group.members)
        }
    }

    /** Only the owner: dissolves the group so it is removed on every member's device. */
    suspend fun dissolveGroup(groupChatId: ChatId): Result<Unit> = runCancellableCatching {
        mutex.withLock {
            val group = activeGroup(groupIdOf(groupChatId))
            require(group.owner == myId()) { "Only the owner can dissolve the group" }

            val dissolving = group.copy(revision = nextRevision(group.revision))
            broadcast(dissolving, envelope(SayLoGroupEnvelope.Type.DISSOLVE, dissolving), "", recipients = group.members)
            store.put(dissolving.asDissolved())
            chatRoomRepository.deleteRoom(groupChatId)
        }
    }

    suspend fun sendText(groupChatId: ChatId, text: String, replyToMessageId: String?): Result<ChatMessage> = runCancellableCatching {
        val group = activeGroup(groupIdOf(groupChatId))

        val local = chatEngine.sendUserMessage(
            chatId = groupChatId,
            content = ChatMessage.Content.Text(text),
            replyToMessageId = replyToMessageId,
        )
        val message = envelope(SayLoGroupEnvelope.Type.MESSAGE, group, messageId = local.id, text = text)
            .copy(replyTo = replyToMessageId?.removePrefix("${group.groupId}:"))
        mutex.withLock { broadcast(group, message, SayLoMessageMeta.strip(text).takeUnless { isTransient(text) }.orEmpty()) }
        local
    }

    /** The file of a group message is on the network: from now on the members can be told where it is. */
    suspend fun onAttachmentUploaded(groupChatId: ChatId, messageId: String, attachment: Attachment.Hosted) {
        val group = store.get(groupIdOf(groupChatId))?.takeIf { !it.left } ?: return
        val message = chatEngine.findMessage(groupChatId, messageId) ?: return

        val media = envelope(
            type = SayLoGroupEnvelope.Type.MEDIA,
            group = group,
            messageId = messageId,
            text = (message.content as? ChatMessage.Content.RichText)?.text,
        ).copy(
            media = attachment,
            replyTo = message.replyToMessageId?.removePrefix("${group.groupId}:"),
        )
        mutex.withLock { broadcast(group, media, "") }
    }

    suspend fun sendEdit(groupChatId: ChatId, localMessageId: String, newText: String): Result<Unit> = runCancellableCatching {
        val group = activeGroup(groupIdOf(groupChatId))
        val text = SayLoMessageMeta.append(newText, messageLifecycle.remainingMeta(localMessageId))
        val edit = envelope(SayLoGroupEnvelope.Type.EDIT, group, messageId = localMessageId, text = text)
        mutex.withLock { broadcast(group, edit, "") }
    }

    suspend fun deleteForMe(groupChatId: ChatId, localMessageId: String): Result<Unit> = runCancellableCatching {
        val groupId = groupIdOf(groupChatId)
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
        val authorId = author?.hex() ?: myId()
        val chats = contactsRepository.getContacts().map { ChatId.fromContact(it.accountId) }
        val copies = chatMessageRepository.getTextMessagesContaining(chats, SAYLO_GROUP_MARKER)
            .filter { it.carriesTextOf(groupId, messageId, authorId, isOurs = author == null) }
            .filter(shouldDelete)
        messageLifecycle.deleteNow(copies)
    }

    private fun ChatMessage.carriesTextOf(groupId: String, messageId: String, authorId: String, isOurs: Boolean): Boolean {
        val envelope = (content as? ChatMessage.Content.Text)?.text?.let(SayLoGroupEnvelope::parse) ?: return false
        if (envelope.groupId != groupId) return false

        val relayed = envelope.relayed
        val carried = if (relayed != null) {
            if (relayed.author != authorId) return false
            SayLoGroupEnvelope.parsePayload(relayed.payload) ?: return false
        } else {
            val isFromAuthor = if (isOurs) origin.isUser() else (origin as? ChatMessageOrigin.Contact)?.contactAccountId?.hex() == authorId
            if (!isFromAuthor) return false
            envelope
        }
        return carried.messageId == messageId && carried.type in TEXT_CARRIERS
    }

    suspend fun deleteForEveryone(groupChatId: ChatId, localMessageId: String): Result<Unit> = runCancellableCatching {
        val group = activeGroup(groupIdOf(groupChatId))
        val deletion = envelope(SayLoGroupEnvelope.Type.DELETE, group, messageId = localMessageId)
        mutex.withLock { broadcast(group, deletion, "") }
        deleteEnvelopes(group.groupId, localMessageId, author = null) { true }
    }.flatMap { messageDeletion.deleteForMe(groupChatId, localMessageId) }

    suspend fun createPoll(groupChatId: ChatId, question: String, options: List<String>): Result<Unit> = runCancellableCatching {
        val group = activeGroup(groupIdOf(groupChatId))
        val cleanOptions = options.map { it.trim() }.filter { it.isNotEmpty() }.take(10)
        require(question.isNotBlank() && cleanOptions.size >= 2)

        val draft = SayLoPoll(group.groupId, "", "", question.trim(), cleanOptions, emptyMap())
        val local = chatEngine.sendUserMessage(chatId = groupChatId, content = ChatMessage.Content.Text(polls.render(draft)))
        val poll = SayLoPoll(group.groupId, local.id, local.id, draft.question, cleanOptions, emptyMap())
        val envelope = envelope(SayLoGroupEnvelope.Type.POLL, group, messageId = poll.pollId, text = poll.question).copy(options = cleanOptions)
        mutex.withLock {
            polls.put(poll)
            broadcast(group, envelope, poll.question)
        }
    }

    fun isPoll(localMessageId: String): Boolean = polls.byLocalMessage(localMessageId) != null

    suspend fun vote(groupChatId: ChatId, pollLocalMessageId: String, optionIndex: Int): Result<Unit> = runCancellableCatching {
        mutex.withLock {
            val group = activeGroup(groupIdOf(groupChatId))
            val poll = polls.byLocalMessage(pollLocalMessageId) ?: error("Unknown poll")
            val updated = polls.withVote(poll, myId(), optionIndex) ?: error("No such option")
            polls.put(updated)
            rerender(groupChatId, updated)

            broadcast(group, envelope(SayLoGroupEnvelope.Type.VOTE, group, messageId = poll.pollId, text = optionIndex.toString()), "")
        }
    }

    suspend fun sendReaction(groupChatId: ChatId, localMessageId: String, emoji: String, added: Boolean): Result<Unit> = runCancellableCatching {
        val group = activeGroup(groupIdOf(groupChatId))
        val type = if (added) SayLoGroupEnvelope.Type.REACT else SayLoGroupEnvelope.Type.UNREACT
        val envelope = envelope(type, group, messageId = localMessageId.removePrefix("${group.groupId}:"), text = emoji)
        mutex.withLock { broadcast(group, envelope, "") }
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

    suspend fun leaveGroup(groupChatId: ChatId): Result<Unit> = runCancellableCatching {
        mutex.withLock {
            val group = store.get(groupIdOf(groupChatId)) ?: return@withLock
            if (!group.left) announceLeaving(group)
            store.put(group.copy(left = true, removed = false, pending = emptyMap(), unrouted = emptyMap(), early = emptyList()))
            chatRoomRepository.deleteRoom(groupChatId)
        }
    }

    private suspend fun announceLeaving(group: SayLoGroup) {
        val me = myId()
        val heir = (group.members.filter { it in group.ready } + group.members).firstOrNull { it != me }

        if (group.owner == me && heir != null) {
            val handedOver = group.changedByOwner(group.name, group.members - me, heir, nextRevision(group.revision))
            broadcast(handedOver, envelope(SayLoGroupEnvelope.Type.UPDATE, handedOver), "")
        }
        // Clients up to beta.6 only know this one.
        val current = store.get(group.groupId) ?: group
        broadcast(current, envelope(SayLoGroupEnvelope.Type.LEAVE, current), "")
    }

    /** Doing it again after a failure is harmless. */
    suspend fun onEnvelopeReceived(sender: Contact, received: ChatMessage, envelope: SayLoGroupEnvelope): Result<Unit> {
        // Both can take a while, and every group would have to wait.
        runCancellableCatching { learnNames(sender.accountId, envelope) }.logFailure("Names of group members not updated")
        runCancellableCatching { deleteCopiesOfDeleted(sender.accountId, envelope) }.logFailure("Copies of a group message not deleted")

        return mutex.withLock { receive(sender, received, envelope) }
            .logFailure("SayLo group envelope from ${sender.accountId} not handled")
    }

    private suspend fun learnNames(sender: AccountId, envelope: SayLoGroupEnvelope) {
        val group = store.get(envelope.groupId)
        val author = envelope.relayed?.author ?: sender.hex()
        val isNamed = envelope.relayed == null || (group != null && author in group.members)
        // What they wrote before we knew that they joined is about to be shown.
        val joining = group?.early.orEmpty().map { it.author }.filter { author == group?.owner && it !in group.members }

        withTimeoutOrNull(NAMES_LIMIT) {
            (listOf(author).filter { isNamed } + joining).distinct().forEach { names.nameOf(it.toAccountId()) }
        }
    }

    /** Only for a message we have: whatever comes after its own deletion is not kept in the first place. */
    private suspend fun deleteCopiesOfDeleted(sender: AccountId, envelope: SayLoGroupEnvelope) {
        val relayed = envelope.relayed
        val carried = if (relayed == null) envelope else SayLoGroupEnvelope.parsePayload(relayed.payload) ?: return
        if (carried.type != SayLoGroupEnvelope.Type.DELETE || carried.groupId != envelope.groupId) return

        val messageId = carried.messageId ?: return
        val authorId = relayed?.author ?: sender.hex()
        val group = store.get(envelope.groupId)?.takeIf { !it.left && sender.hex() in it.members && authorId in it.members } ?: return
        if (copyOf(group.groupId, messageId, authorId) == null) return
        if (relayed != null && !signer.isSignedBy(relayed.author, relayed.payload, relayed.signature)) return

        deleteEnvelopes(group.groupId, messageId, authorId.toAccountId()) { true }
    }

    private fun isDeleted(chatId: ChatId, messageId: String, author: AccountId): Boolean = messageLifecycle.isTombstoned(
        ChatMessage.new(messageId = messageId, chatId = chatId, content = ChatMessage.Content.Text(""), origin = ChatMessageOrigin.Contact(author))
    )

    /** Our copy of what [authorId] wrote, or null when we don't have it or somebody else wrote it. */
    private suspend fun copyOf(groupId: String, messageId: String, authorId: String): ChatMessage? =
        chatEngine.findMessage(SayLoGroupsExtension.chatIdFor(groupId), "$groupId:$messageId")
            ?.takeIf { (it.origin as? ChatMessageOrigin.Contact)?.contactAccountId?.hex() == authorId }

    private suspend fun receive(sender: Contact, received: ChatMessage, envelope: SayLoGroupEnvelope): Result<Unit> =
        runCancellableCatching {
            val senderId = sender.accountId.hex()
            val relayed = envelope.relayed
            if (envelope.type == SayLoGroupEnvelope.Type.ASK) {
                if (!sender.isBlocked) handleAsk(sender.accountId, token = envelope.groupId)
            } else if (relayed != null) {
                handleRelayed(senderId, received, envelope.groupId, relayed)
            } else if (envelope.type != SayLoGroupEnvelope.Type.RELAY) {
                val group = store.get(envelope.groupId)
                if (group?.dissolved == true) {
                    remindOfDissolving(group, sender.accountId, envelope.type)
                    return@runCancellableCatching
                }
                group?.let { learnFrom(it, senderId, envelope) }
                handle(senderId, received, envelope, ourId = ourIdFor(sender))
            }
        }

    /** They were not reached at the time: their phone had not joined yet, or their SayLo was too old. */
    private suspend fun remindOfDissolving(group: SayLoGroup, sender: AccountId, receivedType: SayLoGroupEnvelope.Type) {
        val isDone = receivedType == SayLoGroupEnvelope.Type.LEAVE || receivedType == SayLoGroupEnvelope.Type.DISSOLVE
        if (isDone || group.owner != myId() || sender.hex() !in group.members) return
        val dissolve = stamped(envelope(SayLoGroupEnvelope.Type.DISSOLVE, group), group, reach = emptySet())
        sendWire(sender, dissolve.toWireText(""), lifetime = null)
    }

    suspend fun createInviteLink(groupId: String): Result<Unit> = runCancellableCatching {
        require(activeGroup(groupId).owner == myId()) { "Only the owner can invite with a link" }
        invites.createToken(groupId)
    }

    suspend fun askToJoin(link: SayLoGroupLink): Result<Unit> = runCancellableCatching {
        val ask = SayLoGroupEnvelope(
            type = SayLoGroupEnvelope.Type.ASK,
            groupId = link.token,
            name = link.groupName,
            members = emptyList(),
            messageId = null,
            text = null,
        )
        chatEngine.sendUserMessage(
            chatId = ChatId.fromContact(link.owner.toAccountId()),
            content = ChatMessage.Content.Text(ask.toWireText("")),
        )
        invites.rememberAsked(SayLoAskedGroup(link.owner, link.groupName))
    }

    private suspend fun handleAsk(sender: AccountId, token: String) {
        val group = invites.groupOf(token)?.let(store::get)?.takeIf { !it.left && it.owner == myId() } ?: return
        val senderId = sender.hex()

        // They may have lost the group, for instance with a new phone.
        if (senderId in group.members) {
            invite(group, setOf(senderId))
            return
        }
        if (!invites.addRequest(SayLoJoinRequest(group.groupId, senderId))) return

        runCancellableCatching { notifier.get().notifyJoinRequest(group.groupId, senderId, names.cachedNameOf(sender), group.name) }
            .onFailure { Timber.w(it, "Request to join not notified") }
    }

    private suspend fun handleRelayed(senderId: String, received: ChatMessage, groupId: String, relayed: SayLoGroupEnvelope.Relayed) {
        val carried = SayLoGroupEnvelope.parsePayload(relayed.payload) ?: return
        // The news that the group is gone reaches us before the copy we have to pass on.
        val group = store.get(groupId)
            ?.takeIf { !it.left || (it.dissolved && carried.type == SayLoGroupEnvelope.Type.DISSOLVE) } ?: return
        if (senderId !in group.members || carried.groupId != groupId || carried.type !in RELAYED_TYPES) return
        if (!signer.isSignedBy(relayed.author, relayed.payload, relayed.signature)) {
            Timber.w("Group message with a wrong signature dropped")
            return
        }
        hideCarrierOfTransient(received, carried)

        if (relayed.recipients.isNotEmpty()) {
            if (relayed.author == senderId) passOn(group, relayed, carried)
            return
        }

        val isBlocked = contactsRepository.getBlockedContacts().any { it.accountId.hex() == relayed.author }
        if (relayed.author == myId() || isBlocked) return
        val uniqueId = carried.uniqueId ?: return
        if (store.wasReceived(relayed.author, uniqueId)) return
        // Should we become contacts one day, we already know that their client understands groups.
        if (relayed.author in group.members) store.put(group.copy(ready = group.ready + relayed.author))

        handle(relayed.author, received, carried, ourId = myId())
        store.markReceived(relayed.author, uniqueId)
    }

    private suspend fun passOn(group: SayLoGroup, relayed: SayLoGroupEnvelope.Relayed, carried: SayLoGroupEnvelope) {
        // Somebody the owner has just taken out must still receive the news.
        val isUpdate = carried.type == SayLoGroupEnvelope.Type.UPDATE && relayed.author == group.owner
        val recipients = relayed.recipients.filter { isUpdate || it in group.members }.toSet()
        val contacts = reachable(group.copy(members = group.members + recipients))
        val wire = envelope(SayLoGroupEnvelope.Type.RELAY, group)
            .copy(members = emptyList(), relayed = relayed.copy(recipients = emptyList()))
            .toWireText("")

        val updated = recipients.mapNotNull(contacts::get).fold(group) { current, member ->
            sendOrQueue(current, member, wire, lifetimeOf(carried.text))
        }
        store.put(updated)
    }

    private suspend fun handle(authorId: String, received: ChatMessage?, envelope: SayLoGroupEnvelope, ourId: String) {
        hideCarrierOfTransient(received, envelope)

        val before = store.get(envelope.groupId)
        if (before == null) {
            receiveInvite(authorId, envelope, ourId)
            return
        }
        // We left it ourselves: coming back takes another yes.
        if (before.left && !before.removed && !before.dissolved) {
            val isNews = invites.receivedFrom(before.groupId) != null ||
                (envelope.type == SayLoGroupEnvelope.Type.INVITE && authorId == before.owner && isNewer(envelope.revision, before.revision))
            if (isNews) receiveInvite(authorId, envelope, ourId)
            return
        }

        val known = adoptOwnerChange(before, authorId, envelope, ourId)
        if (known.left) return
        if (authorId !in known.members) {
            if (envelope.type in MESSAGE_TYPES || envelope.type in FOLLOW_UP_TYPES) keepForLater(known, authorId, envelope)
            return
        }

        val author = authorId.toAccountId()
        val chatId = SayLoGroupsExtension.chatIdFor(known.groupId)

        when (envelope.type) {
            SayLoGroupEnvelope.Type.MESSAGE -> {
                val text = envelope.text ?: return
                saveReceived(known, author, received, envelope) { authorName -> ChatMessage.Content.Text("$authorName\n$text") }
                handleFollowUps(known.groupId, envelope.messageId, ourId)
            }

            SayLoGroupEnvelope.Type.MEDIA -> {
                val media = envelope.media ?: return
                saveReceived(known, author, received, envelope) { authorName ->
                    ChatMessage.Content.RichText("$authorName\n${envelope.text.orEmpty()}", listOf(media))
                }
                envelope.messageId?.let { copyOf(known.groupId, it, authorId) }?.let { downloadOnce(it) }
                handleFollowUps(known.groupId, envelope.messageId, ourId)
            }

            SayLoGroupEnvelope.Type.POLL -> {
                val pollId = envelope.messageId ?: return
                val question = envelope.text ?: return
                if (envelope.options.size < 2) return

                val copyId = "${known.groupId}:$pollId"
                val existing = polls.byPollId(known.groupId, pollId)
                if (existing != null && (existing.localMessageId != copyId || chatEngine.findMessage(chatId, copyId) != null)) return
                val poll = existing ?: SayLoPoll(known.groupId, pollId, copyId, question, envelope.options, emptyMap()).also(polls::put)
                saveReceived(known, author, received, envelope) { authorName ->
                    ChatMessage.Content.Text("$authorName\n" + polls.render(poll))
                }
                handleFollowUps(known.groupId, pollId, ourId)
            }

            SayLoGroupEnvelope.Type.VOTE -> {
                val poll = envelope.messageId?.let { polls.byPollId(known.groupId, it) } ?: return keepForLater(known, authorId, envelope)
                val updated = envelope.text?.toIntOrNull()?.let { polls.withVote(poll, authorId, it) } ?: return
                polls.put(updated)
                rerender(chatId, updated)
            }

            SayLoGroupEnvelope.Type.REACT,
            SayLoGroupEnvelope.Type.UNREACT -> {
                val emoji = envelope.text?.take(16) ?: return
                val messageId = envelope.messageId ?: return
                val localId = localIdFor(chatId, known.groupId, messageId) ?: return keepForLater(known, authorId, envelope)
                val reaction = ChatMessageReaction(
                    messageId = localId,
                    content = ChatMessageReactionContent(emoji),
                    origin = ChatMessageOrigin.Contact(author),
                    timestamp = System.currentTimeMillis(),
                )
                if (envelope.type == SayLoGroupEnvelope.Type.REACT) {
                    chatMessageRepository.addReaction(reaction, chatId)
                } else {
                    chatMessageRepository.removeMessageReaction(reaction, chatId)
                }
            }

            SayLoGroupEnvelope.Type.EDIT -> {
                val text = envelope.text ?: return
                val copyId = "${known.groupId}:${envelope.messageId ?: return}"
                val message = chatEngine.findMessage(chatId, copyId)
                if (message == null) {
                    if (!isDeleted(chatId, copyId, author)) keepForLater(known, authorId, envelope)
                    return
                }
                if ((message.origin as? ChatMessageOrigin.Contact)?.contactAccountId?.hex() != authorId) return
                // An edited text would hide the votes.
                if (polls.byLocalMessage(copyId) != null) return

                val newText = "${names.cachedNameOf(author)}\n$text"
                val content = when (val old = message.content) {
                    is ChatMessage.Content.RichText -> ChatMessage.Content.RichText(newText, old.attachments)
                    else -> ChatMessage.Content.Text(newText)
                }
                chatEngine.saveRevision(
                    messageId = copyId,
                    content = content,
                    chatId = chatId,
                    timestamp = received?.timestamp ?: System.currentTimeMillis(),
                )
            }

            SayLoGroupEnvelope.Type.DELETE -> {
                val messageId = envelope.messageId ?: return
                if (received == null && copyOf(known.groupId, messageId, authorId) != null) {
                    deleteEnvelopes(known.groupId, messageId, author) { true }
                }
                messageDeletion.onDeletionReceived(
                    chatId = chatId,
                    messageId = "${known.groupId}:$messageId",
                    editor = ChatMessageOrigin.Contact(author),
                )
            }

            SayLoGroupEnvelope.Type.LEAVE -> {
                val remaining = known.withoutMember(authorId)
                store.put(remaining)
                if (known.owner == myId()) confirmMembers(remaining)
            }

            SayLoGroupEnvelope.Type.DISSOLVE -> {
                if (authorId != known.owner) return
                store.put(known.asDissolved())
                chatRoomRepository.deleteRoom(chatId)
            }

            // What they say about the group itself has already been taken in; ASK never gets here.
            SayLoGroupEnvelope.Type.ASK,
            SayLoGroupEnvelope.Type.INVITE,
            SayLoGroupEnvelope.Type.JOIN,
            SayLoGroupEnvelope.Type.UPDATE,
            SayLoGroupEnvelope.Type.RELAY -> Unit
        }
    }

    /** Not everyone hears a goodbye, or hears it in the same order as our changes. */
    private suspend fun confirmMembers(group: SayLoGroup) {
        val confirmed = group.copy(revision = nextRevision(group.revision))
        store.put(confirmed)
        broadcast(confirmed, envelope(SayLoGroupEnvelope.Type.UPDATE, confirmed), "")
    }

    /**
     * Somebody wants us in a group. Answering tells its members which of them we have a chat with, so nothing is sent
     * until the user agrees. A JOIN can overtake the owner's INVITE when there are 3+ members, and members invite whoever
     * has not answered yet: what they say is only remembered, and the user is asked when the owner invites us.
     */
    private suspend fun receiveInvite(senderId: String, envelope: SayLoGroupEnvelope, ourId: String) {
        val waiting = invites.receivedFrom(envelope.groupId)
        if (waiting != null) {
            updateInvite(waiting, senderId, envelope, ourId)
            return
        }

        val introduced = invites.introducedTo(envelope.groupId)
        if (envelope.type == SayLoGroupEnvelope.Type.DISSOLVE) {
            if (introduced != null && introduced.isSpokenForBy(senderId)) invites.removeIntroduced(envelope.groupId)
            return
        }

        val isIntroduction = envelope.type == SayLoGroupEnvelope.Type.INVITE || envelope.type == SayLoGroupEnvelope.Type.JOIN
        if (!isIntroduction || senderId !in envelope.members || !envelope.isForUs(ourId)) return
        if (contactsRepository.getBlockedContacts().any { it.accountId.hex() == senderId }) return

        val isFromOwner = envelope.type == SayLoGroupEnvelope.Type.INVITE &&
            senderId == (envelope.owner ?: SayLoGroup.ownerOfOldGroup(envelope.members))
        if (!isFromOwner) {
            val payload = envelope.toPayload()
            val updated = introduced?.takeIf { it.inviter != senderId }?.let { it.copy(heard = it.heard + (senderId to payload)) }
            invites.putIntroduced(updated ?: SayLoGroupInvite(envelope.groupId, senderId, payload, introduced?.heard.orEmpty()))
            return
        }
        val heard = introduced?.let { it.heard + (it.inviter to it.payload) }.orEmpty() - senderId

        val isAnswer = envelope.type == SayLoGroupEnvelope.Type.INVITE &&
            envelope.owner == senderId &&
            invites.takeAsked(SayLoAskedGroup(senderId, envelope.name))
        if (isAnswer) {
            enterGroup(senderId, envelope, heard)
            invites.removeIntroduced(envelope.groupId)
            return
        }

        val invite = SayLoGroupInvite(envelope.groupId, senderId, envelope.toPayload(), heard)
        if (!invites.addReceived(invite)) return
        invites.removeIntroduced(envelope.groupId)
        runCancellableCatching {
            notifier.get().notifyGroupInvite(envelope.groupId, senderId.toAccountId(), names.cachedNameOf(senderId.toAccountId()), envelope.name)
        }.onFailure { Timber.w(it, "Group invite not notified") }
    }

    private fun SayLoGroupInvite.isSpokenForBy(member: String): Boolean =
        member == inviter || member == SayLoGroupEnvelope.parsePayload(payload)?.owner

    private suspend fun updateInvite(waiting: SayLoGroupInvite, senderId: String, envelope: SayLoGroupEnvelope, ourId: String) {
        val current = SayLoGroupEnvelope.parsePayload(waiting.payload) ?: return invites.removeReceived(waiting.groupId)
        val speaksForGroup = waiting.isSpokenForBy(senderId)

        when (envelope.type) {
            SayLoGroupEnvelope.Type.DISSOLVE -> if (speaksForGroup) invites.removeReceived(waiting.groupId)

            SayLoGroupEnvelope.Type.INVITE,
            SayLoGroupEnvelope.Type.UPDATE,
            SayLoGroupEnvelope.Type.JOIN -> {
                val isNewer = speaksForGroup && envelope.type != SayLoGroupEnvelope.Type.JOIN && isNewer(envelope.revision, current.revision)
                when {
                    isNewer && !envelope.isForUs(ourId) -> invites.removeReceived(waiting.groupId)
                    isNewer && senderId in envelope.members -> invites.updateReceived(waiting.copy(inviter = senderId, payload = envelope.toPayload()))
                    senderId in current.members -> invites.updateReceived(waiting.copy(heard = waiting.heard + (senderId to envelope.toPayload())))
                }
            }

            else -> Unit
        }
    }

    private suspend fun SayLoGroupEnvelope.isForUs(ourId: String): Boolean = ourId in members || myId() in members

    suspend fun acceptInvite(groupId: String): Result<Unit> = runCancellableCatching {
        mutex.withLock {
            val invite = invites.receivedFrom(groupId) ?: return@withLock
            val envelope = SayLoGroupEnvelope.parsePayload(invite.payload) ?: error("Unreadable invite")
            enterGroup(invite.inviter, envelope, invite.heard)
            invites.removeReceived(groupId)
        }
    }

    suspend fun refuseInvite(groupId: String): Result<Unit> = runCancellableCatching {
        mutex.withLock {
            val invite = invites.receivedFrom(groupId) ?: return@withLock
            invites.refuse(groupId)

            val group = SayLoGroupEnvelope.parsePayload(invite.payload)?.let { newGroup(invite.inviter, it, heard = emptyMap()) } ?: return@withLock
            val contacts = reachable(group)
            val admin = contacts[group.owner] ?: contacts[invite.inviter] ?: return@withLock
            sendWire(admin, stamped(envelope(SayLoGroupEnvelope.Type.LEAVE, group), group, reach = emptySet()).toWireText(""), lifetime = null)
        }
    }

    private suspend fun enterGroup(senderId: String, envelope: SayLoGroupEnvelope, heard: Map<String, String>) {
        val group = newGroup(senderId, envelope, heard)
        store.put(group)
        ensureRoom(group)
        sendJoin(group)
    }

    private fun newGroup(senderId: String, envelope: SayLoGroupEnvelope, heard: Map<String, String>): SayLoGroup {
        val answers = heard.filterKeys { it in envelope.members }.mapValues { SayLoGroupEnvelope.parsePayload(it.value) } + (senderId to envelope)

        return SayLoGroup.new(
            groupId = envelope.groupId,
            name = envelope.name,
            description = envelope.description,
            members = envelope.members,
            ready = answers.keys,
            owner = envelope.owner ?: SayLoGroup.ownerOfOldGroup(envelope.members),
            revision = envelope.revision.takeIf(::isPlausible) ?: 0L,
        ).copy(reach = answers.mapNotNull { (member, answer) -> answer?.reach?.let { member to it } }.toMap())
    }

    private suspend fun sendJoin(group: SayLoGroup) {
        val contacts = reachable(group)
        val join = stamped(envelope(SayLoGroupEnvelope.Type.JOIN, group), group, contacts.keys).toWireText("")
        contacts.values.forEach { sendWire(it, join, lifetime = null) }
        store.put(group.copy(informed = group.informed + contacts.keys))
    }

    private suspend fun adoptOwnerChange(group: SayLoGroup, authorId: String, envelope: SayLoGroupEnvelope, ourId: String): SayLoGroup {
        if (group.dissolved) return group
        val isInvitedBack = group.left && envelope.type == SayLoGroupEnvelope.Type.INVITE
        if (group.left && !isInvitedBack) return group
        if (authorId != group.owner || !isNewer(envelope.revision, group.revision)) return group

        val changed = group.changedByOwner(envelope.name, envelope.members, envelope.owner ?: group.owner, envelope.revision)
            .copy(description = envelope.description ?: group.description)
        if (ourId !in envelope.members && myId() !in envelope.members) {
            return changed.copy(left = true, removed = true).also { store.put(it) }
        }

        val adopted = changed.copy(left = false, removed = false)
        store.put(adopted)
        ensureRoom(adopted)
        updateRoomName(group, adopted)
        if (isInvitedBack) sendJoin(adopted)
        handleEarly(adopted, ourId)
        return store.get(group.groupId) ?: adopted
    }

    private fun keepForLater(group: SayLoGroup, authorId: String, envelope: SayLoGroupEnvelope) {
        // The new text of a vanishing message would outlive it if the message never came.
        if (envelope.type == SayLoGroupEnvelope.Type.EDIT && isTransient(envelope.text)) return
        store.put(group.withEarly(EarlyGroupMessage(authorId, envelope.toPayload())))
    }

    /** Edits, reactions and votes that overtook the message they are about. */
    private suspend fun handleFollowUps(groupId: String, messageId: String?, ourId: String) {
        val group = store.get(groupId) ?: return
        val due = group.early.filter { early ->
            early.author in group.members &&
                SayLoGroupEnvelope.parsePayload(early.payload)?.let { it.type in FOLLOW_UP_TYPES && it.messageId == messageId } == true
        }
        if (due.isEmpty()) return
        store.put(group.copy(early = group.early - due.toSet()))
        // The message itself may have been deleted before it got here.
        if (messageId == null || localIdFor(SayLoGroupsExtension.chatIdFor(groupId), groupId, messageId) == null) return
        due.forEach { early -> SayLoGroupEnvelope.parsePayload(early.payload)?.let { handle(early.author, null, it, ourId) } }
    }

    private suspend fun handleEarly(group: SayLoGroup, ourId: String) {
        val (due, waiting) = group.early.partition { it.author in group.members }
        if (due.isEmpty()) return
        store.put(group.copy(early = waiting))
        due.forEach { early -> SayLoGroupEnvelope.parsePayload(early.payload)?.let { handle(early.author, null, it, ourId) } }
    }

    private suspend fun saveReceived(
        group: SayLoGroup,
        author: AccountId,
        received: ChatMessage?,
        envelope: SayLoGroupEnvelope,
        content: (authorName: String) -> ChatMessage.Content,
    ) {
        val messageId = envelope.messageId ?: return
        ensureRoom(group)

        val chatId = SayLoGroupsExtension.chatIdFor(group.groupId)
        val authorName = names.cachedNameOf(author)
        val copy = ChatMessage.new(
            messageId = "${group.groupId}:$messageId",
            chatId = chatId,
            content = content(authorName),
            origin = ChatMessageOrigin.Contact(author),
            status = ChatMessage.Status.NEW,
            replyToMessageId = envelope.replyTo?.let { localIdFor(chatId, group.groupId, it) },
        )
        if (!chatEngine.saveMessage(copy, onConflict = ChatMessageSaveConflictStrategy.IGNORE)) {
            // Its author took it back before it got here.
            if (received != null && messageLifecycle.isTombstoned(copy)) messageLifecycle.expireIn(received.id, RECEIVED_CARRIER_LIFETIME)
            return
        }

        envelope.text?.let(SayLoMessageMeta::extract)?.let { messageLifecycle.track(copy, it, incoming = true) }
        runCancellableCatching { notifier.get().notifyGroupMessage(chatId, group.name, copy, sentAt = received?.timestamp ?: copy.timestamp) }
            .onFailure { Timber.w(it, "Group message not notified") }
    }

    private suspend fun downloadOnce(message: ChatMessage) {
        val attachment = (message.content as? ChatMessage.Content.RichText)?.attachments?.firstOrNull()
        val media = (attachment as? Attachment.Hosted)?.takeIf { it.uri == null } ?: return
        if (fileDownloadRepository.isQueued(message.id)) return

        fileDownloadRepository.addDownloadToQueue(
            FileDownload.new(
                messageId = message.id,
                chatId = message.chatId,
                identifier = media.identifier,
                ticket = media.ticket,
                nodeUrl = media.nodeUrl,
                mimeType = media.meta.mimeType,
            )
        )
        fileDownloadStarter.startDownloading()
    }

    private suspend fun ensureRoom(group: SayLoGroup) {
        chatRoomRepository.createRoom(
            CreateRoomRequest(chatId = SayLoGroupsExtension.chatIdFor(group.groupId), name = group.name, icon = null)
        )
    }

    private suspend fun updateRoomName(before: SayLoGroup, after: SayLoGroup) {
        if (before.name == after.name) return
        chatRoomRepository.updateRoomMetadata(SayLoGroupsExtension.chatIdFor(after.groupId), RoomMetadata(name = after.name, icon = null))
    }

    /** Members we can write to directly: everyone in the group we have a 1:1 chat with, except us. */
    private suspend fun reachable(group: SayLoGroup): Map<String, AccountId> {
        val me = myId()
        return contactsRepository.getContacts()
            .filterNot { it.isBlocked || it.isPeerLeft }
            .associate { it.accountId.hex() to it.accountId }
            .filterKeys { it != me && it in group.members }
    }

    /** Who runs a client with groups, whom they can write to, and whatever was waiting to know it. */
    private suspend fun learnFrom(group: SayLoGroup, senderId: String, envelope: SayLoGroupEnvelope) {
        // Whoever is leaving needs neither an answer nor what was waiting for them.
        if (group.left || senderId !in group.members || envelope.type == SayLoGroupEnvelope.Type.LEAVE) return
        val contacts = reachable(group)
        val sender = contacts[senderId] ?: return
        val queued = group.pending[senderId].orEmpty()

        val isUninformed = envelope.reach != null && senderId !in group.informed
        val updated = group.copy(
            ready = group.ready + senderId,
            pending = group.pending - senderId,
            reach = if (envelope.reach != null) group.reach + (senderId to envelope.reach) else group.reach,
            informed = if (isUninformed) group.informed + senderId else group.informed,
        )
        if (updated == group) return
        store.put(updated)

        if (isUninformed) {
            val join = stamped(envelope(SayLoGroupEnvelope.Type.JOIN, updated), updated, contacts.keys)
            sendWire(sender, join.toWireText(""), lifetime = null)
        }
        queued.forEach { sendWire(sender, it, lifetimeOf(SayLoGroupEnvelope.parse(it)?.text)) }
        routeWaiting(updated, contacts)
    }

    private suspend fun invite(group: SayLoGroup, invited: Set<String>) {
        val contacts = reachable(group)
        val invite = stamped(envelope(SayLoGroupEnvelope.Type.INVITE, group), group, contacts.keys).toWireText(inviteLine(group))
        val current = store.get(group.groupId) ?: group
        invited.mapNotNull(contacts::get).forEach { sendWire(it, invite, lifetime = null) }
        store.put(current.copy(informed = current.informed + (invited intersect contacts.keys)))
    }

    /** Members who answered get it now; the others get it as soon as they join, instead of never. */
    private suspend fun broadcast(group: SayLoGroup, envelope: SayLoGroupEnvelope, humanLine: String, recipients: Set<String>? = null) {
        val everyone = (recipients ?: group.members) - myId()
        // Whoever is being removed is no longer a member, but still has to hear about it.
        val contacts = reachable(group.copy(members = group.members + everyone))
        val payload = stamped(envelope, group, contacts.keys).toPayload()
        val wire = SayLoGroupEnvelope.wireTextOf(payload, humanLine)

        val current = store.get(group.groupId) ?: group
        val newContacts = (group.members intersect contacts.keys) - current.ready - current.informed
        if (newContacts.isNotEmpty()) {
            val invite = stamped(envelope(SayLoGroupEnvelope.Type.INVITE, group), group, contacts.keys).toWireText(inviteLine(group))
            newContacts.forEach { sendWire(contacts.getValue(it), invite, lifetime = null) }
        }
        val informed = current.copy(informed = current.informed + newContacts + (everyone intersect contacts.keys intersect current.ready))
        val afterDirect = everyone.mapNotNull(contacts::get).fold(informed) { state, member ->
            sendOrQueue(state, member, wire, lifetimeOf(envelope.text))
        }

        val missing = everyone - contacts.keys
        val unrouted = missing.associateWith { (afterDirect.unrouted[it].orEmpty() + payload).takeLast(MAX_PENDING) }
        val updated = afterDirect.copy(unrouted = afterDirect.unrouted + unrouted)
        store.put(updated)
        routeWaiting(updated, contacts)
    }

    /** Hands over what is waiting for members we have no chat with, as far as somebody can reach them. */
    private suspend fun routeWaiting(group: SayLoGroup, contacts: Map<String, AccountId>) {
        if (group.unrouted.isEmpty()) return

        val nowDirect = group.unrouted.keys intersect contacts.keys
        val afterDirect = nowDirect.fold(group) { state, member ->
            group.unrouted.getValue(member).fold(state) { current, payload ->
                sendOrQueue(current, contacts.getValue(member), SayLoGroupEnvelope.wireTextOf(payload, ""), lifetimeOfPayload(payload))
            }
        }

        val waiting = group.unrouted - nowDirect
        val routes = SayLoGroupRoutes.plan(
            missing = waiting.keys,
            relays = contacts.keys intersect group.ready,
            reach = group.reach,
            owner = group.owner,
        )
        // Payload by payload, not member by member: each one is signed once and keeps its place in the conversation.
        waiting.filterKeys { it !in routes.unreachable }.values.flatten().distinct().forEach { payload ->
            val relayed = SayLoGroupEnvelope.Relayed(author = myId(), payload = payload, signature = signer.sign(payload), recipients = emptyList())
            routes.byRelay.forEach { (relay, members) ->
                val recipients = members.filter { payload in waiting.getValue(it) }
                if (recipients.isNotEmpty()) {
                    val wire = envelope(SayLoGroupEnvelope.Type.RELAY, group)
                        .copy(members = emptyList(), relayed = relayed.copy(recipients = recipients))
                        .toWireText("")
                    sendWire(contacts.getValue(relay), wire, lifetimeOfPayload(payload))
                }
            }
        }

        store.put(afterDirect.copy(unrouted = waiting.filterKeys { it in routes.unreachable }))
    }

    private suspend fun sendOrQueue(group: SayLoGroup, member: AccountId, wire: String, lifetime: Duration?): SayLoGroup {
        val key = member.hex()
        if (key in group.ready) {
            sendWire(member, wire, lifetime)
            return group
        }
        // Their app may not have groups at all, and would show the wire text as it is.
        if (key !in group.members) return group
        return group.copy(pending = group.pending + (key to (group.pending[key].orEmpty() + wire).takeLast(MAX_PENDING)))
    }

    private suspend fun sendWire(to: AccountId, wireText: String, lifetime: Duration?) {
        runCancellableCatching {
            val carrier = chatEngine.sendUserMessage(chatId = ChatId.fromContact(to), content = ChatMessage.Content.Text(wireText))
            if (lifetime != null) messageLifecycle.expireIn(carrier.id, lifetime)
        }.onFailure { Timber.w(it, "SayLo group envelope to $to not queued") }
    }

    /** The text is now in the group, where it will vanish; the hidden message it came in must not outlive it. */
    private fun hideCarrierOfTransient(received: ChatMessage?, envelope: SayLoGroupEnvelope) {
        if (received != null && isTransient(envelope.text)) messageLifecycle.expireIn(received.id, RECEIVED_CARRIER_LIFETIME)
    }

    private fun isTransient(text: String?): Boolean = lifetimeOf(text) != null

    private fun lifetimeOfPayload(payload: String): Duration? = lifetimeOf(SayLoGroupEnvelope.parsePayload(payload)?.text)

    private fun lifetimeOf(text: String?): Duration? {
        val meta = text?.let(SayLoMessageMeta::extract) ?: return null
        val timer = meta[SayLoMessageMeta.EXPIRES_IN_SECONDS]?.toLongOrNull()?.takeIf { it > 0 }?.seconds
        val viewOnce = VIEW_ONCE_CARRIER_LIFETIME.takeIf { SayLoMessageMeta.VIEW_ONCE in meta }
        return listOfNotNull(timer, viewOnce).minOrNull()
    }

    private fun stamped(envelope: SayLoGroupEnvelope, group: SayLoGroup, reach: Set<String>) = envelope.copy(
        name = group.name,
        description = group.description,
        members = group.members.toList(),
        owner = group.owner,
        revision = group.revision,
        reach = reach,
        uniqueId = UUID.randomUUID().toString(),
    )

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

    private fun groupIdOf(chatId: ChatId): String = SayLoGroupsExtension.groupIdOf(chatId) ?: error("Not a group chat")

    private fun activeGroup(groupId: String): SayLoGroup = store.get(groupId)?.takeIf { !it.left } ?: error("Unknown group $groupId")

    // A clock value rather than a counter: a group restored from a backup has lost count.
    private fun nextRevision(current: Long): Long = maxOf(now(), (current.takeIf(::isPlausible) ?: 0L) + 1)

    /** One from far in the future would keep every later owner from changing the group. */
    private fun isPlausible(revision: Long): Boolean = revision <= now() + MAX_CLOCK_DIFFERENCE.inWholeSeconds

    private fun isNewer(revision: Long, known: Long): Boolean =
        isPlausible(revision) && revision > (known.takeIf(::isPlausible) ?: 0L)

    private fun now(): Long = System.currentTimeMillis() / 1000

    private fun inviteLine(group: SayLoGroup) = context.getString(RCommon.string.saylo_group_invite_line, group.name)

    suspend fun myId(): String = accountRepository.getWalletAccount().defaultAccountId().hex()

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
private const val MAX_DESCRIPTION = 500

private val RECEIVED_CARRIER_LIFETIME = 1.minutes
private val VIEW_ONCE_CARRIER_LIFETIME = 1.days
private val MAX_CLOCK_DIFFERENCE = 1.days
private val NAMES_LIMIT = 10.seconds

private val TEXT_CARRIERS = setOf(
    SayLoGroupEnvelope.Type.MESSAGE,
    SayLoGroupEnvelope.Type.MEDIA,
    SayLoGroupEnvelope.Type.EDIT,
    SayLoGroupEnvelope.Type.POLL,
)

private val MESSAGE_TYPES = setOf(SayLoGroupEnvelope.Type.MESSAGE, SayLoGroupEnvelope.Type.MEDIA, SayLoGroupEnvelope.Type.POLL)

/** About a message that has to be here first. */
private val FOLLOW_UP_TYPES = setOf(
    SayLoGroupEnvelope.Type.EDIT,
    SayLoGroupEnvelope.Type.DELETE,
    SayLoGroupEnvelope.Type.REACT,
    SayLoGroupEnvelope.Type.UNREACT,
    SayLoGroupEnvelope.Type.VOTE,
)

private val RELAYED_TYPES = SayLoGroupEnvelope.Type.entries.toSet() -
    setOf(SayLoGroupEnvelope.Type.ASK, SayLoGroupEnvelope.Type.RELAY, SayLoGroupEnvelope.Type.INVITE, SayLoGroupEnvelope.Type.JOIN)
