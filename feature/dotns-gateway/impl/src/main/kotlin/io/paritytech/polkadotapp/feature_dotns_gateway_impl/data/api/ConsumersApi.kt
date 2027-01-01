package io.paritytech.polkadotapp.feature_dotns_gateway_impl.data.api

import io.novasama.substrate_sdk_android.runtime.metadata.RuntimeMetadata
import io.novasama.substrate_sdk_android.runtime.metadata.module.Module
import io.novasama.substrate_sdk_android.runtime.metadata.moduleOrNull
import io.novasama.substrate_sdk_android.runtime.metadata.storageOrNull
import io.paritytech.polkadotapp.chains.storage.source.query.api.QueryableModule
import io.paritytech.polkadotapp.chains.storage.source.query.api.QueryableStorageEntry1
import io.paritytech.polkadotapp.chains.storage.source.query.api.storage1
import io.paritytech.polkadotapp.chains.util.Modules
import io.paritytech.polkadotapp.chains.util.WithRuntime
import io.paritytech.polkadotapp.common.domain.model.AccountId
import io.paritytech.polkadotapp.feature_dotns_gateway_impl.data.model.OnChainConsumerRecord

// individuality-community#129 removes this storage together with the usernames kept in `Consumers`.
private const val USERNAME_OWNER_STORAGE = "UsernameOwnerOf"

@JvmInline
value class ConsumersApi(override val module: Module) : QueryableModule

/** Null once the People chain no longer keeps usernames. */
val RuntimeMetadata.consumersWithUsernames: ConsumersApi?
    get() = moduleOrNull(Modules.RESOURCES)
        ?.takeIf { it.storageOrNull(USERNAME_OWNER_STORAGE) != null }
        ?.let(::ConsumersApi)

context(withRuntime: WithRuntime)
val ConsumersApi.consumers: QueryableStorageEntry1<AccountId, OnChainConsumerRecord>
    get() = storage1("Consumers")
