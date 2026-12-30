package io.paritytech.polkadotapp.feature_chats_impl.domain.groups

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SayLoGroupPollsTest {
    private val polls = SayLoGroupPolls(contextWithPreferences())

    @Test
    fun `a group with many polls leaves those of the others alone`() {
        polls.put(poll("quiet", "first"))
        repeat(51) { polls.put(poll("busy", "$it")) }

        assertNotNull(polls.byPollId("quiet", "first"))
        assertNull(polls.byPollId("busy", "0"))
        assertEquals(50, polls.ofGroup("busy").size)
    }

    private fun poll(groupId: String, pollId: String) = SayLoPoll(groupId, pollId, "$groupId:$pollId", "Where?", listOf("here", "there"), emptyMap())
}
