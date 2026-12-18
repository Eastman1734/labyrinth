package labyrinth.core

import kotlin.test.*

class RngTest {
    @Test fun matchesReferenceSplitMix64Vector() {
        // Эталон: SplitMix64 с seed = 0 даёт 0xE220A8397B1DCDAF первым значением
        assertEquals(0xE220A8397B1DCDAFUL.toLong(), SplitMix64(0).nextLong())
    }

    @Test fun sameSeedSameSequence() {
        val a = SplitMix64(12345); val b = SplitMix64(12345)
        repeat(1000) { assertEquals(a.nextLong(), b.nextLong()) }
    }

    @Test fun rangesAreRespected() {
        val r = SplitMix64(7)
        repeat(10_000) {
            val i = r.nextInt(13); assertTrue(i in 0 until 13, "nextInt out of range: $i")
            val d = r.nextDouble(); assertTrue(d >= 0.0 && d < 1.0, "nextDouble out of range: $d")
        }
    }
}
