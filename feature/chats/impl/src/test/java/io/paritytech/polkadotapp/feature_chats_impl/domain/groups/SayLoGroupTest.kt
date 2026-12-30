package io.paritytech.polkadotapp.feature_chats_impl.domain.groups

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SayLoGroupTest {
    private val group = SayLoGroup.new("group", "Group", null, listOf("a", "b"), emptySet(), owner = "a", revision = 1)

    @Test
    fun `whoever has too much waiting loses their oldest`() {
        val bob = EarlyGroupMessage("b", "from b")

        val updated = (0..SayLoGroup.MAX_EARLY_PER_AUTHOR).fold(group.withEarly(bob)) { current, index ->
            current.withEarly(EarlyGroupMessage("a", "$index"))
        }

        assertTrue(bob in updated.early)
        assertEquals((1..SayLoGroup.MAX_EARLY_PER_AUTHOR).map { "$it" }, updated.early.filter { it.author == "a" }.map { it.payload })
    }

    @Test
    fun `when there is too much in all, whoever has most makes room`() {
        val bob = EarlyGroupMessage("b", "from b")
        val authors = 0..SayLoGroup.MAX_EARLY / SayLoGroup.MAX_EARLY_PER_AUTHOR

        val updated = authors.flatMap { author -> (0 until SayLoGroup.MAX_EARLY_PER_AUTHOR).map { EarlyGroupMessage("author $author", "$it") } }
            .fold(group.withEarly(bob), SayLoGroup::withEarly)

        assertEquals(SayLoGroup.MAX_EARLY, updated.early.size)
        assertTrue(bob in updated.early)
    }

    @Test
    fun `the same message waits once`() {
        val message = EarlyGroupMessage("a", "payload")

        assertEquals(listOf(message), group.withEarly(message).withEarly(message).early)
    }
}
