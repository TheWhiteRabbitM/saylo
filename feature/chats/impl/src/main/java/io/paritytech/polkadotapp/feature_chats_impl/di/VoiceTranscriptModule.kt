package io.paritytech.polkadotapp.feature_chats_impl.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.voice.VoiceTranscriber
import io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.voice.VoiceTranscriptController

@Module
@InstallIn(SingletonComponent::class)
internal interface VoiceTranscriptModule {
    @Binds
    fun bindVoiceTranscriptController(impl: VoiceTranscriber): VoiceTranscriptController
}
