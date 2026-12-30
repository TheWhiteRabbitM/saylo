package io.paritytech.polkadotapp.feature_chats_impl.domain.groups

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SayLoGroupStoreTest {
    private val context = contextWithPreferences()
    private val store = SayLoGroupStore(context)

    @Test
    fun `a received id counts only for its author`() {
        store.markReceived("anna", "id")

        assertTrue(store.wasReceived("anna", "id"))
        assertFalse(store.wasReceived("bruno", "id"))
    }

    @Test
    fun `an id with a comma stays one id`() {
        store.markReceived("anna", "id,bruno:other")

        val reopened = SayLoGroupStore(context)

        assertTrue(reopened.wasReceived("anna", "id,bruno:other"))
        assertFalse(reopened.wasReceived("bruno", "other"))
    }
}
