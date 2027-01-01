package io.paritytech.polkadotapp.feature_dotns_gateway_impl.data.model

import io.paritytech.polkadotapp.common.domain.model.toDataByteArray
import io.paritytech.polkadotapp.common.domain.model.x25519OrNull
import io.paritytech.polkadotapp.common.utils.scale.AccountEcdhKeyScale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OnChainConsumerRecordTest {
    @Test
    fun `keeps the name and the chat key`() {
        val names = record("bob.07").toDomain()

        assertEquals("bob.07", names?.liteLabel)
        assertNull(names?.fullLabel)
        assertEquals(KEY, names?.liteChatKey?.x25519OrNull()?.bytes)
    }

    @Test
    fun `a name without digits is not accepted`() {
        listOf("bob", "", "bob.", "bob.x7", "Bob.07", "bob .07").forEach { assertNull(it, record(it).toDomain()) }
    }

    private fun record(name: String) = OnChainConsumerRecord(AccountEcdhKeyScale.X25519(KEY), name)

    private companion object {
        val KEY = ByteArray(32) { 1 }.toDataByteArray()
    }
}
