package io.paritytech.polkadotapp.feature_chats_impl.di

import io.paritytech.polkadotapp.feature_chats_impl.domain.telegram.TelegramChatsExtension
import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.SayLoGroupsExtension
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import io.paritytech.polkadotapp.feature_chats_api.domain.extension.ChatExtension
import io.paritytech.polkadotapp.feature_chats_api.domain.middleware.bot.ChatBotStateController
import io.paritytech.polkadotapp.feature_chats_impl.domain.middleware.bot.RealChatBotStateController
import io.paritytech.polkadotapp.feature_chats_impl.domain.middleware.bot.sample.SampleBot
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal interface ChatBotsModule {
    @Binds
    @IntoSet
    fun bindSayLoGroupsExtension(impl: SayLoGroupsExtension): ChatExtension

    @Binds
    @IntoSet
    fun bindTelegramChatsExtension(impl: TelegramChatsExtension): ChatExtension

    @Binds
    @Singleton
    @IntoSet
    fun bindSampleBot(impl: SampleBot): ChatExtension

    @Binds
    @Singleton
    fun bindChatBotStateController(impl: RealChatBotStateController): ChatBotStateController
}
