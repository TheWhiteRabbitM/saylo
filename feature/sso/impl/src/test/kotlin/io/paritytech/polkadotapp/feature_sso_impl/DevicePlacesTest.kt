package io.paritytech.polkadotapp.feature_sso_impl

import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.paritytech.polkadotapp.common.domain.model.toDataByteArray
import io.paritytech.polkadotapp.feature_account_api.domain.usecase.SharedSecretDerivationUseCase
import io.paritytech.polkadotapp.feature_sso_impl.data.DevicePlaceStorage
import io.paritytech.polkadotapp.feature_sso_impl.domain.devices.DevicePlaces
import io.paritytech.polkadotapp.feature_statement_store_api.domain.DeviceStatementChannels.Session
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class DevicePlacesTest {
    private val occupants = mutableMapOf<Int, DevicePlaceStorage.Occupant>()
    private var order = 0L
    private val storage = mockk<DevicePlaceStorage> {
        every { occupantOf(any()) } answers { occupants[firstArg()] }
        every { assign(any(), any()) } answers {
            occupants[firstArg()] = DevicePlaceStorage.Occupant(secondArg<DevicePlaceStorage.Occupant>().sessionId, ++order)
        }
    }
    private val secrets = mockk<SharedSecretDerivationUseCase> {
        coEvery { deriveForDomain(any()).privateKey.bytes } returns ByteArray(32) { 5 }.toDataByteArray()
    }
    private val places = DevicePlaces(storage, secrets)

    @Test
    fun `linking again and again never takes more than two places`() = runTest {
        repeat(10) { places.assign("device-$it", linkedSessionIds = emptySet()) }

        assertEquals(2, occupants.size)
        assertEquals(setOf("device-8", "device-9"), occupants.values.map { it.sessionId }.toSet())
    }

    @Test
    fun `a new device takes over the channels of the one that left`() = runTest {
        places.assign("laptop", linkedSessionIds = emptySet())
        places.assign("old", linkedSessionIds = setOf("laptop"))
        val left = places.channelsFor("old", Session.SYNC)!!

        places.assign("new", linkedSessionIds = setOf("laptop"))

        val taken = places.channelsFor("new", Session.SYNC)!!
        assertArrayEquals(left.request, taken.request)
        assertArrayEquals(left.response, taken.response)
        assertNull(places.channelsFor("old", Session.SYNC))
        assertNotNull(places.channelsFor("laptop", Session.SYNC))
    }

    @Test
    fun `a third device has channels of its own`() = runTest {
        places.assign("a", linkedSessionIds = emptySet())
        places.assign("b", linkedSessionIds = setOf("a"))
        places.assign("c", linkedSessionIds = setOf("a", "b"))

        assertNull(places.channelsFor("c", Session.SIGN_IN))
    }

    @Test
    fun `no two statements share a channel`() = runTest {
        places.assign("a", linkedSessionIds = emptySet())
        places.assign("b", linkedSessionIds = setOf("a"))

        val channels = listOf("a", "b").flatMap { id -> Session.entries.map { places.channelsFor(id, it)!! } }
            .flatMap { listOf(it.request, it.response) } + listOf(places.answerChannel())
        assertEquals(9, channels.map { it.toList() }.toSet().size)
    }
}
