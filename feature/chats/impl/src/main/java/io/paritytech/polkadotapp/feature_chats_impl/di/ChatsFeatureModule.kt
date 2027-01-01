package io.paritytech.polkadotapp.feature_chats_impl.di

import io.paritytech.polkadotapp.feature_chats_api.domain.profile.SayLoPhotoRepository
import io.paritytech.polkadotapp.feature_chats_api.domain.profile.SayLoProfileRepository
import io.paritytech.polkadotapp.feature_chats_impl.domain.identitySigning.ChatIdentityStatements
import io.paritytech.polkadotapp.feature_chats_impl.domain.profile.SayLoNicknameStore
import io.paritytech.polkadotapp.feature_chats_impl.domain.profile.SayLoPhotoStore
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import dagger.multibindings.Multibinds
import io.paritytech.polkadotapp.feature_chats_api.domain.middleware.bot.CustomChatHeaderRenderer
import io.paritytech.polkadotapp.feature_chats_api.domain.model.ChatOriginCustomConfiguration
import io.paritytech.polkadotapp.feature_chats_api.presentation.ChatStarter
import io.paritytech.polkadotapp.feature_chats_impl.RealChatStarter
import io.paritytech.polkadotapp.feature_chats_impl.domain.callHistory.CallHistoryInteractor
import io.paritytech.polkadotapp.feature_chats_impl.domain.callHistory.RealCallHistoryInteractor
import io.paritytech.polkadotapp.feature_chats_impl.domain.chatSearch.ChatSearchInteractor
import io.paritytech.polkadotapp.feature_chats_impl.domain.chatSearch.RealChatSearchInteractor
import io.paritytech.polkadotapp.feature_chats_impl.domain.interactors.AddContactInteractor
import io.paritytech.polkadotapp.feature_chats_impl.domain.interactors.ChatListInteractor
import io.paritytech.polkadotapp.feature_chats_impl.domain.interactors.RealAddContactInteractor
import io.paritytech.polkadotapp.feature_chats_impl.domain.interactors.RealChatListInteractor
import io.paritytech.polkadotapp.feature_chats_impl.domain.sessions.signer.ContactChatSigners
import io.paritytech.polkadotapp.feature_chats_impl.domain.sessions.signer.RealContactChatSigners
import io.paritytech.polkadotapp.feature_chats_impl.domain.shareToChat.RealShareToChatInteractor
import io.paritytech.polkadotapp.feature_chats_impl.domain.shareToChat.ShareToChatInteractor
import io.paritytech.polkadotapp.feature_chats_impl.domain.usecase.GetChatPeerContactDataUseCase
import io.paritytech.polkadotapp.feature_chats_impl.domain.usecase.RealGetChatPeerContactDataUseCase
import io.paritytech.polkadotapp.feature_chats_impl.domain.usecase.RealWaitForChatExistsUseCase
import io.paritytech.polkadotapp.feature_chats_impl.domain.usecase.WaitForChatExistsUseCase
import io.paritytech.polkadotapp.feature_chats_impl.presentation.search.scan.ContactAddressScanContentParser
import io.paritytech.polkadotapp.feature_chats_impl.presentation.search.scan.SecurityCodeScanContentParser
import io.paritytech.polkadotapp.feature_scan_api.domain.ScanContentParser
import io.paritytech.polkadotapp.feature_statement_store_api.domain.NeededIdentityStatements

@Module
@InstallIn(SingletonComponent::class)
interface ChatsFeatureModule {
    @Binds
    @IntoSet
    fun bindChatIdentityStatements(impl: ChatIdentityStatements): NeededIdentityStatements

    @Binds
    fun bindChatListInteractor(impl: RealChatListInteractor): ChatListInteractor

    @Binds
    fun bindCallHistoryInteractor(impl: RealCallHistoryInteractor): CallHistoryInteractor

    @Binds
    fun bindSayLoProfileRepository(impl: SayLoNicknameStore): SayLoProfileRepository

    @Binds
    fun bindSayLoPhotoRepository(impl: SayLoPhotoStore): SayLoPhotoRepository

    @Binds
    fun bindChatSearchInteractor(impl: RealChatSearchInteractor): ChatSearchInteractor

    @Binds
    fun bindAddContactInteractor(impl: RealAddContactInteractor): AddContactInteractor

    @Binds
    fun bindShareToChatInteractor(impl: RealShareToChatInteractor): ShareToChatInteractor

    @Binds
    fun bindWaitForChatExistsUseCase(impl: RealWaitForChatExistsUseCase): WaitForChatExistsUseCase

    @Binds
    @IntoSet
    fun bindContactAddressScanContentParser(impl: ContactAddressScanContentParser): ScanContentParser

    @Binds
    @IntoSet
    fun bindSecurityCodeScanContentParser(impl: SecurityCodeScanContentParser): ScanContentParser

    @Binds
    fun bindChatStarter(real: RealChatStarter): ChatStarter

    @Binds
    fun bindContactChatSigners(impl: RealContactChatSigners): ContactChatSigners

    @Binds
    fun bindGetChatPeerContactDataUseCase(impl: RealGetChatPeerContactDataUseCase): GetChatPeerContactDataUseCase

    @Multibinds
    fun customChatHeaderRenderers(): Map<String, CustomChatHeaderRenderer>

    @Multibinds
    fun chatOriginCustomConfigurations(): Map<String, ChatOriginCustomConfiguration>
}
