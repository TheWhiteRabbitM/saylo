package io.paritytech.polkadotapp.feature_chats_impl.domain.backup

import io.novasama.substrate_sdk_android.koltinx_serialization_scale.binary.annotations.EnumIndex
import kotlinx.serialization.Serializable

/** What SayLo keeps outside the message sync. Part of the backup file format: only add variants, never change one. */
@Serializable
sealed interface ChatBackupLocalState {
    @Serializable
    @EnumIndex(0)
    class Profile(
        val myNickname: String,
        val contactNicknames: List<BackupContactNickname>,
        val timers: List<BackupTimer>,
        val hiddenChats: List<String>,
    ) : ChatBackupLocalState

    @Serializable
    @EnumIndex(1)
    class Group(
        val groupId: String,
        val name: String,
        val members: List<String>,
        val ready: List<String>,
        val polls: List<BackupPoll>,
    ) : ChatBackupLocalState

    @Serializable
    @EnumIndex(2)
    class GroupMessages(
        val groupId: String,
        val messages: List<BackupGroupMessage>,
    ) : ChatBackupLocalState
}

@Serializable
class BackupContactNickname(val accountId: String, val nickname: String)

@Serializable
class BackupTimer(val chatKey: String, val seconds: UInt)

@Serializable
class BackupPoll(
    val pollId: String,
    val localMessageId: String,
    val question: String,
    val options: List<String>,
    val votes: List<BackupVote>,
)

@Serializable
class BackupVote(val voter: String, val option: UInt)

/** [author] and [replyTo] are empty when the message is ours or answers nothing. */
@Serializable
class BackupGroupMessage(
    val id: String,
    val author: String,
    val text: String,
    val timestamp: ULong,
    val status: String,
    val replyTo: String,
)
