package io.paritytech.polkadotapp.feature_chats_impl.domain.groups

import org.junit.Assert.assertEquals
import org.junit.Test

class SayLoGroupRoutesTest {
    @Test
    fun `picks two relays for each member and prefers the owner`() {
        val routes = SayLoGroupRoutes.plan(
            missing = setOf("x"),
            relays = setOf("a", "b", "owner"),
            reach = mapOf("a" to setOf("x"), "b" to setOf("x"), "owner" to setOf("x")),
            owner = "owner",
        )

        assertEquals(mapOf("owner" to listOf("x"), "a" to listOf("x")), routes.byRelay)
        assertEquals(emptySet<String>(), routes.unreachable)
    }

    @Test
    fun `tells who nobody can reach`() {
        val routes = SayLoGroupRoutes.plan(
            missing = setOf("x", "y"),
            relays = setOf("a"),
            reach = mapOf("a" to setOf("x"), "stranger" to setOf("y")),
            owner = null,
        )

        assertEquals(mapOf("a" to listOf("x")), routes.byRelay)
        assertEquals(setOf("y"), routes.unreachable)
    }
}
