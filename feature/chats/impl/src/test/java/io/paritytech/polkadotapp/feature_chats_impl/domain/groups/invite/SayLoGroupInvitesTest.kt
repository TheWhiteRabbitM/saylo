package io.paritytech.polkadotapp.feature_chats_impl.domain.groups.invite

import io.paritytech.polkadotapp.feature_chats_impl.domain.groups.contextWithPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SayLoGroupInvitesTest {
    private val context = contextWithPreferences()
    private val invites = SayLoGroupInvites(context)

    @Test
    fun `a member who tells us about many groups leaves what others told alone`() {
        invites.putIntroduced(introduction("quiet", "bruno"))
        repeat(6) { invites.putIntroduced(introduction("busy $it", "anna")) }

        assertNotNull(invites.introducedTo("quiet"))
        assertNull(invites.introducedTo("busy 0"))
        assertNotNull(invites.introducedTo("busy 5"))
    }

    @Test
    fun `what members told us is not an invite and survives a restart`() {
        val introduction = introduction("group", "anna")
        invites.putIntroduced(introduction)

        val reopened = SayLoGroupInvites(context)

        assertEquals(introduction, reopened.introducedTo("group"))
        assertTrue(reopened.observe().value.received.isEmpty())
    }

    @Test
    fun `a link from a backup does not replace a newer one`() {
        val token = invites.createToken("group")

        invites.restore("group", "old", requests = listOf("anna"), declined = emptyList())
        invites.restore("other", "saved", requests = listOf("anna"), declined = listOf("bruno"))

        assertEquals(token, invites.tokenOf("group"))
        assertEquals("saved", invites.tokenOf("other"))
        assertEquals(listOf(SayLoJoinRequest("other", "anna")), invites.observe().value.requests)
        assertEquals(setOf(SayLoJoinRequest("other", "bruno")), invites.observe().value.declined)
    }

    private fun introduction(groupId: String, member: String) = SayLoGroupInvite(groupId, member, "payload", mapOf("carla" to "payload"))
}
