package io.paritytech.polkadotapp.feature_chats_impl.domain.originDisplay

import kotlinx.coroutines.ExperimentalCoroutinesApi
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.toAccountId
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.SayLoGroupsExtension
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.SayLoGroupNames
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.SayLoGroupStore
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.Flow
import io.paritytech.polkadotapp.feature_account_api.data.repository.AccountRepository
import io.paritytech.polkadotapp.feature_account_api.data.repository.getAccountByIdOrThrow
import io.paritytech.polkadotapp.feature_chats_api.domain.model.OpenChatRequest
import io.paritytech.polkadotapp.feature_chats_impl.domain.ChatEngine
import io.paritytech.polkadotapp.feature_chats_impl.domain.chatDisplay.ChatDisplayGenerator
import javax.inject.Inject

class MessageOriginDisplayResolverProvider @Inject internal constructor(
    private val chatEngine: ChatEngine,
    private val chatDisplayGenerator: ChatDisplayGenerator,
    private val dmChatMessageOriginDisplayResolver: DmChatMessageOriginDisplayResolver.Factory,
    private val accountRepository: AccountRepository,
    private val groupStore: SayLoGroupStore,
    private val groupNames: SayLoGroupNames,
) {
    fun observeResolver(request: OpenChatRequest): Flow<MessageOriginDisplayResolver> = flow {
        val resolver = getResolver(request)
        val groupId = (request as? OpenChatRequest.ExistingChat)?.chatId?.let(SayLoGroupsExtension::groupIdOf)
        if (groupId == null) {
            emit(resolver)
        } else {
            emitAll(observeGroupResolver(groupId, resolver))
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    // Emitted again once the names of the members have been looked up.
    private fun observeGroupResolver(groupId: String, roomResolver: MessageOriginDisplayResolver): Flow<MessageOriginDisplayResolver> {
        val resolver = GroupMessageOriginDisplayResolver(groupNames, roomResolver)

        return groupStore.observe()
            .map { groups -> groups[groupId]?.members.orEmpty() }
            .distinctUntilChanged()
            .transformLatest { members ->
                emit(resolver)
                members.forEach { groupNames.nameOf(it.toAccountId()) }
                emit(resolver)
            }
    }

    private suspend fun getResolver(request: OpenChatRequest): MessageOriginDisplayResolver {
        return when (request) {
            is OpenChatRequest.ExistingChat -> chatEngine.originDisplayResolver(request.chatId)

            is OpenChatRequest.StartChatWithContact -> dmChatMessageOriginDisplayResolver.create(
                chatDisplay = chatDisplayGenerator.generateAccountChatDisplay(
                    accountId = request.contactAccountId,
                    username = request.username?.getDisplayUsername(),
                    avatarUrl = request.avatar
                ),
                ourAccountId = accountRepository.getAccountByIdOrThrow(request.ourMetaAccountId)
                    .defaultAccountId()
            )
        }
    }
}
