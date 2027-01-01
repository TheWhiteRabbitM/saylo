package io.paritytech.polkadotapp.lightclient

import com.neovisionaries.ws.client.WebSocketFactory
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import io.paritytech.polkadotapp.chains.multiNetwork.connection.DirectChainStatus
import io.paritytech.polkadotapp.chains.multiNetwork.connection.DirectConnection
import io.paritytech.polkadotapp.common.presentation.AppInitializer
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

internal class LightClientDirectConnection @Inject constructor(
    private val lightClient: LightClient,
    private val settings: LightClientSettings,
) : DirectConnection {
    override fun isEnabled(): Boolean = settings.isEnabled()

    override fun setEnabled(enabled: Boolean) = settings.setEnabled(enabled)

    override fun observeStatuses(): Flow<List<DirectChainStatus>> = lightClient.observeStatuses()

    override fun socketFactoryFor(genesisHash: String): WebSocketFactory? {
        if (!lightClient.serves(genesisHash)) return null

        return ProviderWebSocketFactory { listener -> lightClient.connect(genesisHash, listener) }
    }
}

@Module
@InstallIn(SingletonComponent::class)
internal interface LightClientModule {
    @Binds
    fun bindDirectConnection(impl: LightClientDirectConnection): DirectConnection

    @Binds
    @IntoSet
    fun bindLightClientStateSaver(impl: LightClientStateSaver): AppInitializer
}
