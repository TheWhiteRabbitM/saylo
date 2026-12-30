package io.paritytech.polkadotapp.feature_transaction_storage_impl.domain.slotAllocator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PickClaimTest {
    @Test
    fun `chats can use every claim`() {
        assertEquals(99u, pickClaim(free = setOf(99u), max = 100, sparing = false))
        assertNull(pickClaim(free = emptySet(), max = 100, sparing = false))
    }

    @Test
    fun `public images leave half of the claims to the chats`() {
        assertEquals(49u, pickClaim(free = (49u until 100u).toSet(), max = 100, sparing = true))
        assertNull(pickClaim(free = (50u until 100u).toSet(), max = 100, sparing = true))
    }
}
