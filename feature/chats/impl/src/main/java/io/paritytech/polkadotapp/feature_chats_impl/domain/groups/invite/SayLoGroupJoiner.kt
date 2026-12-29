package io.paritytech.polkadotapp.feature_chats_impl.domain.groups.invite

import io.paritytech.polkadotapp.feature_account_api.domain.model.SharedSecretDerivationDomain
import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import io.paritytech.polkadotapp.common.data.memory.ComputationalScope
import io.paritytech.polkadotapp.common.domain.model.AccountId
import io.paritytech.polkadotapp.common.presentation.AppInitializer
import io.paritytech.polkadotapp.common.utils.flatMap
import io.paritytech.polkadotapp.feature_account_api.data.repository.AccountRepository
import io.paritytech.polkadotapp.feature_chats_api.domain.interactors.AddContactUseCase
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatMessage
import io.paritytech.polkadotapp.feature_chats_api.domain.model.Contact
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ContactOrigins
import io.paritytech.polkadotapp.feature_chats_impl.data.repository.ContactsRepository
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.SayLoGroupService
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.hex
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.toAccountId
import io.paritytech.polkadotapp.feature_chats_impl.domain.sessions.isActiveChat
import io.paritytech.polkadotapp.feature_chats_impl.domain.usecase.GetChatPeerContactDataUseCase
import io.paritytech.polkadotapp.feature_chats_impl.domain.usecase.requirePeer
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton
import io.paritytech.polkadotapp.common.R as RCommon

enum class SayLoJoinOutcome {
    /** The owner has been asked. */
    ASKED,

    /** The owner has to accept a chat first; the request to join follows by itself. */
    WAITING_FOR_CHAT,
    OWN_LINK,

    /** We have blocked the owner, or they have left the chat with us. */
    NO_CHAT,
}

/** The side of whoever opens an invite link. */
@Singleton
class SayLoGroupJoiner @Inject constructor(
    @ApplicationContext private val context: Context,
    private val contactsRepository: ContactsRepository,
    private val accountRepository: AccountRepository,
    private val addContactUseCase: AddContactUseCase,
    private val getChatPeerContactData: GetChatPeerContactDataUseCase,
    private val groupService: SayLoGroupService,
    private val invites: SayLoGroupInvites,
) : AppInitializer {
    context(scope: ComputationalScope)
    override fun initialize(): Result<Unit> = runCatching {
        combine(invites.observe().map { it.pending }.distinctUntilChanged(), contactsRepository.subscribeContacts()) { pending, contacts ->
            pending.filter { join -> contacts.any { it.accountId.hex() == join.link.owner && it.isActiveChat() } }
        }
            .onEach { due -> due.forEach { askOwner(it.link) } }
            .launchIn(scope)
    }

    suspend fun join(link: SayLoGroupLink): Result<SayLoJoinOutcome> {
        if (link.owner == groupService.myId()) return Result.success(SayLoJoinOutcome.OWN_LINK)

        val owner = link.owner.toAccountId()
        val contact = contactsRepository.getContact(owner)
        return when {
            contact == null -> startChat(owner, link).map { waitForChat(link) }
            contact.isActiveChat() -> askOwner(link).map { SayLoJoinOutcome.ASKED }
            contact.canBecomeActive() -> Result.success(waitForChat(link))
            else -> Result.success(SayLoJoinOutcome.NO_CHAT)
        }
    }

    private fun Contact.canBecomeActive(): Boolean = !isBlocked && !isPeerLeft

    private fun waitForChat(link: SayLoGroupLink): SayLoJoinOutcome {
        invites.addPending(link)
        return SayLoJoinOutcome.WAITING_FOR_CHAT
    }

    private suspend fun askOwner(link: SayLoGroupLink): Result<Unit> = groupService.askToJoin(link)
        .onSuccess { invites.removePending(link) }
        .onFailure { Timber.w(it, "Request to join a group not sent") }

    private suspend fun startChat(owner: AccountId, link: SayLoGroupLink): Result<Unit> {
        return getChatPeerContactData.requirePeer(owner).flatMap { peer ->
            addContactUseCase.addContactWithChatRequest(
                contactAccountId = peer.accountId,
                username = peer.username,
                avatar = null,
                chatKey = peer.chatKey.bytes.value,
                sharedSecretDerivationDomain = SharedSecretDerivationDomain.CHAT,
                ourMetaAccountId = accountRepository.getWalletAccount().id,
                origin = ContactOrigins.CONTACT_CHAT,
                welcomeMessage = ChatMessage.Content.RichText(
                    text = context.getString(RCommon.string.group_join_welcome, link.groupName),
                    attachments = emptyList(),
                ),
            )
        }
    }
}
