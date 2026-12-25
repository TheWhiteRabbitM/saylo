package io.paritytech.polkadotapp.feature_chats_impl.presentation.feed.dust

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class DustCloudTest {
    private val red = 0xFFFF0000.toInt()

    @Test
    fun `empty parts make no dust`() {
        val pixels = IntArray(100) { if (it % 10 < 5) red else 0 }

        val (grains, _) = cutIntoGrains(pixels, width = 10, height = 10, grainSize = 1, maxGrains = 1000, random = Random(1))

        assertEquals(50, grains.size)
        assertTrue(grains.all { it.color == red && it.x < 5 })
    }

    @Test
    fun `a large message makes bigger grains, not more`() {
        val (grains, size) = cutIntoGrains(IntArray(90_000) { red }, 300, 300, grainSize = 2, maxGrains = 900, random = Random(1))

        assertEquals(10, size)
        assertEquals(900, grains.size)
    }

    @Test
    fun `every grain starts still and ends its way`() {
        val (grains, _) = cutIntoGrains(IntArray(10_000) { red }, 100, 100, grainSize = 2, maxGrains = 5_000, random = Random(1))

        assertTrue(grains.all { it.travelled(0f) == 0f && it.travelled(1f) >= 0.999f })
        assertTrue(grains.first().travelled(0.5f) > grains.last().travelled(0.5f))
    }

    @Test
    fun `a message smaller than a grain vanishes quietly`() {
        assertTrue(cutIntoGrains(IntArray(1) { red }, 1, 1, grainSize = 4, maxGrains = 10, random = Random(1)).first.isEmpty())
    }
}
