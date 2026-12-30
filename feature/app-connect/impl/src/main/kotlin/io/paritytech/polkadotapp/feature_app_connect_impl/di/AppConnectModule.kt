package io.paritytech.polkadotapp.feature_app_connect_impl.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.paritytech.polkadotapp.feature_app_connect_api.domain.ConnectedAppsRepository
import io.paritytech.polkadotapp.feature_app_connect_impl.data.AndroidAppCallerResolver
import io.paritytech.polkadotapp.feature_app_connect_impl.data.RealConnectedAppsRepository
import io.paritytech.polkadotapp.feature_app_connect_impl.domain.AppCallerResolver

@Module
@InstallIn(SingletonComponent::class)
internal interface AppConnectModule {
    @Binds
    fun bindConnectedAppsRepository(impl: RealConnectedAppsRepository): ConnectedAppsRepository

    @Binds
    fun bindAppCallerResolver(impl: AndroidAppCallerResolver): AppCallerResolver
}
