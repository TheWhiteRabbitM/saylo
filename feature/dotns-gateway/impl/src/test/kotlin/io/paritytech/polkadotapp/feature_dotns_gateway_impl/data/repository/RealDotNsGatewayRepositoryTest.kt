@file:OptIn(ExperimentalStdlibApi::class)

package io.paritytech.polkadotapp.feature_dotns_gateway_impl.data.repository

import io.novasama.substrate_sdk_android.extensions.fromHex
import io.paritytech.polkadotapp.chains.multiNetwork.ChainRegistry
import io.paritytech.polkadotapp.chains.multiNetwork.KnownChains
import io.paritytech.polkadotapp.chains.storage.source.StorageDataSource
import io.paritytech.polkadotapp.common.domain.model.AccountId
import io.paritytech.polkadotapp.common.domain.model.DataByteArray
import io.paritytech.polkadotapp.common.domain.model.toDataByteArray
import io.paritytech.polkadotapp.feature_dotns_api.domain.DotNsTld
import io.paritytech.polkadotapp.feature_dotns_api.domain.DotNsTldProvider
import io.paritytech.polkadotapp.feature_dotns_gateway_api.domain.model.DotNsAccountNames
import io.paritytech.polkadotapp.feature_dotns_gateway_api.domain.model.DotNsBaseNameAvailability
import io.paritytech.polkadotapp.feature_dotns_gateway_impl.data.config.DotNsGatewayConfig
import io.paritytech.polkadotapp.feature_dotns_gateway_impl.data.config.DotNsGatewayConfigProvider
import io.paritytech.polkadotapp.feature_dotns_gateway_impl.data.signer.origins.DotNsGatewayOrigins
import io.paritytech.polkadotapp.feature_revive_api.ReviveContractApi
import io.paritytech.polkadotapp.feature_revive_api.toEvmAccountId
import io.paritytech.polkadotapp.feature_transactions.api.data.ExtrinsicService
import io.paritytech.polkadotapp.test_shared.any
import io.paritytech.polkadotapp.test_shared.eq
import io.paritytech.polkadotapp.test_shared.whenever
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.ArgumentMatchers.isNull
import org.mockito.Mockito.mock
import org.web3j.abi.FunctionEncoder
import org.web3j.abi.TypeReference
import org.web3j.abi.datatypes.Address
import org.web3j.abi.datatypes.Bool
import org.web3j.abi.datatypes.DynamicBytes
import org.web3j.abi.datatypes.Function
import org.web3j.abi.datatypes.Type

class RealDotNsGatewayRepositoryTest {
    private val knownChains = KnownChains(people = "", assetHub = CHAIN_ID, bulletIn = "", hydration = null)
    private val localStorageSource: StorageDataSource = mock()
    private val remoteStorageSource: StorageDataSource = mock()
    private val reviveContractApi: ReviveContractApi = mock()
    private val configProvider: DotNsGatewayConfigProvider = mock()
    private val tldProvider: DotNsTldProvider = mock()
    private val extrinsicService: ExtrinsicService = mock()
    private val dotNsGatewayOrigins: DotNsGatewayOrigins = mock()
    private val chainRegistry: ChainRegistry = mock()
    private val consumerNames: ConsumerNamesDataSource = mock()

    private val repository = RealDotNsGatewayRepository(
        localStorageSource = localStorageSource,
        remoteStorageSource = remoteStorageSource,
        reviveContractApi = reviveContractApi,
        configProvider = configProvider,
        tldProvider = tldProvider,
        extrinsicService = extrinsicService,
        dotNsGatewayOrigins = dotNsGatewayOrigins,
        chainRegistry = chainRegistry,
        knownChains = knownChains,
        consumerNames = consumerNames
    )

    @Test
    fun `TakenByOther when the name is already registered`() = runBlocking<Unit> {
        stubConfig()
        stubChatKey(ByteArray(65) { 7 })

        assertEquals(DotNsBaseNameAvailability.TakenByOther, repository.getBaseNameAvailability(NAME, OUR_ACCOUNT_ID).getOrThrow())
    }

    @Test
    fun `Free when not registered and the queue has no live head`() = runBlocking<Unit> {
        stubConfig()
        stubChatKey(ByteArray(0))
        stubReservation(reserved = false, holder = ByteArray(20))

        assertEquals(DotNsBaseNameAvailability.Free, repository.getBaseNameAvailability(NAME, OUR_ACCOUNT_ID).getOrThrow())
    }

    @Test
    fun `ReservedByUs when our reservation heads the queue`() = runBlocking<Unit> {
        stubConfig()
        stubChatKey(ByteArray(0))
        stubReservation(reserved = true, holder = OUR_ACCOUNT_ID.toEvmAccountId().value)

        assertEquals(DotNsBaseNameAvailability.ReservedByUs, repository.getBaseNameAvailability(NAME, OUR_ACCOUNT_ID).getOrThrow())
    }

    @Test
    fun `TakenByOther when someone else holds the live reservation`() = runBlocking<Unit> {
        stubConfig()
        stubChatKey(ByteArray(0))
        stubReservation(reserved = true, holder = ByteArray(20) { 9 })

        assertEquals(DotNsBaseNameAvailability.TakenByOther, repository.getBaseNameAvailability(NAME, OUR_ACCOUNT_ID).getOrThrow())
    }

    @Test
    fun `a person known only to the People chain is found`() = runBlocking<Unit> {
        stubAssetHubNames(null)
        whenever(consumerNames.getNames(listOf(OUR_ACCOUNT_ID))).thenReturn(Result.success(mapOf(OUR_ACCOUNT_ID to names("bob.07"))))

        assertEquals("bob.07", repository.getAccountName(OUR_ACCOUNT_ID).getOrThrow()?.liteLabel)
    }

    @Test
    fun `an unreadable People chain is a failure and not an unknown person`() = runBlocking<Unit> {
        stubAssetHubNames(null)
        whenever(consumerNames.getNames(listOf(OUR_ACCOUNT_ID))).thenReturn(Result.failure(IllegalStateException()))

        assertTrue(repository.getAccountName(OUR_ACCOUNT_ID).isFailure)
    }

    @Test
    fun `several people are merged and Asset Hub wins`() = runBlocking<Unit> {
        stubAssetHubNames(mapOf(OUR_ACCOUNT_ID to names("alice.42")))
        whenever(consumerNames.getNames(listOf(OTHER_ACCOUNT_ID))).thenReturn(Result.success(mapOf(OTHER_ACCOUNT_ID to names("bob.07"))))

        val found = repository.getAccountNames(listOf(OUR_ACCOUNT_ID, OTHER_ACCOUNT_ID)).getOrThrow()

        assertEquals(mapOf(OUR_ACCOUNT_ID to "alice.42", OTHER_ACCOUNT_ID to "bob.07"), found.mapValues { it.value.liteLabel })
    }

    @Test
    fun `the directory leaves out a name that Asset Hub gives to someone else`() = runBlocking<Unit> {
        stubAssetHubNames(mapOf(OUR_ACCOUNT_ID to names("alice.42")))
        whenever(consumerNames.getAllNames()).thenReturn(
            Result.success(mapOf(OTHER_ACCOUNT_ID to names("alice.42"), THIRD_ACCOUNT_ID to names("bob.07")))
        )

        assertEquals(setOf(OUR_ACCOUNT_ID, THIRD_ACCOUNT_ID), repository.getAllAccountNames().getOrThrow().keys)
    }

    @Test
    fun `the directory still works when the People chain does not answer`() = runBlocking<Unit> {
        stubAssetHubNames(mapOf(OUR_ACCOUNT_ID to names("alice.42")))
        whenever(consumerNames.getAllNames()).thenReturn(Result.failure(IllegalStateException()))

        assertEquals(setOf(OUR_ACCOUNT_ID), repository.getAllAccountNames().getOrThrow().keys)
    }

    private fun names(lite: String) = DotNsAccountNames(liteLabel = lite, fullLabel = null, liteChatKey = null)

    private fun stubAssetHubNames(result: Any?) = runBlocking {
        whenever(remoteStorageSource.query<Any?>(eq(CHAIN_ID), isNull(), any())).thenReturn(result)
    }

    private fun stubConfig() = runBlocking {
        whenever(configProvider.getConfig()).thenReturn(
            Result.success(DotNsGatewayConfig(popControllerAddress = CONTROLLER, popResolverAddress = RESOLVER))
        )
        whenever(tldProvider.getTld()).thenReturn(Result.success(requireNotNull(DotNsTld.parse("dot"))))
    }

    private fun stubChatKey(key: ByteArray) = runBlocking {
        val output = abiEncodeReturnValues(
            listOf(DynamicBytes(key)),
            listOf(object : TypeReference<DynamicBytes>() {})
        )
        whenever(reviveContractApi.callReadOnly(eq(CHAIN_ID), eq(RESOLVER), any(), isNull()))
            .thenReturn(Result.success(output.toDataByteArray()))
    }

    private fun stubReservation(reserved: Boolean, holder: ByteArray) = runBlocking {
        val output = abiEncodeReturnValues(
            listOf(Bool(reserved), Address("0x" + holder.toHexString())),
            listOf(object : TypeReference<Bool>() {}, object : TypeReference<Address>() {})
        )
        whenever(reviveContractApi.callReadOnly(eq(CHAIN_ID), eq(CONTROLLER), any(), isNull()))
            .thenReturn(Result.success(output.toDataByteArray()))
    }

    @Suppress("UNCHECKED_CAST")
    private fun abiEncodeReturnValues(values: List<Type<*>>, typeRefs: List<TypeReference<out Type<*>>>): ByteArray {
        val function = Function("_", values, typeRefs as List<TypeReference<Type<*>>>)
        val encoded = FunctionEncoder.encode(function).fromHex()
        return encoded.copyOfRange(4, encoded.size)
    }

    private companion object {
        const val CHAIN_ID = "asset-hub-chain-id"
        const val NAME = "byteboro"
        val OUR_ACCOUNT_ID: AccountId = ByteArray(32) { 1 }.toDataByteArray()
        val OTHER_ACCOUNT_ID: AccountId = ByteArray(32) { 2 }.toDataByteArray()
        val THIRD_ACCOUNT_ID: AccountId = ByteArray(32) { 3 }.toDataByteArray()
        val CONTROLLER: DataByteArray = ByteArray(20) { 4 }.toDataByteArray()
        val RESOLVER: DataByteArray = ByteArray(20) { 5 }.toDataByteArray()
    }
}
