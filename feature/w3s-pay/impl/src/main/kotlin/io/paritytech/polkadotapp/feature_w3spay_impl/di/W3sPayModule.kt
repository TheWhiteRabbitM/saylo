package io.paritytech.polkadotapp.feature_w3spay_impl.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoMap
import dagger.multibindings.StringKey
import io.paritytech.polkadotapp.feature_coinage_api.domain.submitter.CoinsSubmitter
import io.paritytech.polkadotapp.feature_w3spay_impl.data.config.RealW3sMerchantConfigRepository
import io.paritytech.polkadotapp.feature_w3spay_impl.data.config.W3sMerchantConfigRepository
import io.paritytech.polkadotapp.feature_w3spay_impl.domain.W3S_COINS_SUBMITTER_ID
import io.paritytech.polkadotapp.feature_w3spay_impl.domain.W3sCoinsSubmitter
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal interface W3sPayConfigModule {
    @Binds
    @Singleton
    fun bindW3sMerchantConfigRepository(impl: RealW3sMerchantConfigRepository): W3sMerchantConfigRepository
}

@Module
@InstallIn(SingletonComponent::class)
internal interface W3sPayModule {
    // SayLo is chat only: payment links and payment QR codes have no handler.
    @Binds
    @IntoMap
    @StringKey(W3S_COINS_SUBMITTER_ID)
    fun bindW3sCoinsSubmitter(impl: W3sCoinsSubmitter): CoinsSubmitter
}
