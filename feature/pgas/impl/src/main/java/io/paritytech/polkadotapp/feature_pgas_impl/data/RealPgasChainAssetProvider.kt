package io.paritytech.polkadotapp.feature_pgas_impl.data

import io.paritytech.polkadotapp.chains.multiNetwork.ChainRegistry
import io.paritytech.polkadotapp.chains.multiNetwork.ChainWithAsset
import io.paritytech.polkadotapp.chains.multiNetwork.KnownChains
import io.paritytech.polkadotapp.chains.multiNetwork.chain.model.AssetsAssetId
import io.paritytech.polkadotapp.chains.multiNetwork.chain.model.Chain
import io.paritytech.polkadotapp.chains.multiNetwork.getChain
import io.paritytech.polkadotapp.chains.multiNetwork.withRuntime
import io.paritytech.polkadotapp.chains.util.utilityAsset
import io.paritytech.polkadotapp.feature_pgas_api.domain.PgasChainAssetProvider
import io.paritytech.polkadotapp.feature_pgas_impl.data.blockchain.pgas
import io.paritytech.polkadotapp.feature_pgas_impl.data.blockchain.pgasAssetId
import javax.inject.Inject

class RealPgasChainAssetProvider @Inject constructor(
    private val knownChains: KnownChains,
    private val chainRegistry: ChainRegistry,
) : PgasChainAssetProvider {
    override fun chainId() = knownChains.assetHub

    override suspend fun chain(): Chain = chainRegistry.getChain(chainId())

    // Taken from the chain and not from the list of chains, where its place differs from network to network.
    override suspend fun asset(): Chain.Asset {
        val assetId = chainRegistry.withRuntime(chainId()) { runtime.metadata.pgas.pgasAssetId }

        return Chain.Asset(
            id = assetId.toInt(),
            priceId = null,
            chainId = chainId(),
            symbol = "PGAS",
            precision = chain().utilityAsset.precision,
            type = Chain.Asset.Type.Assets(id = AssetsAssetId.Number(assetId), palletName = null, isSufficient = true),
            name = "PGAS",
            enabled = true,
        )
    }

    override suspend operator fun invoke() = ChainWithAsset(chain = chain(), asset = asset())
}
