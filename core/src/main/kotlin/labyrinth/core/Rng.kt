package labyrinth.core

/**
 * SplitMix64 — маленький детерминированный генератор.
 * Свой, а не kotlin.random.Random: последовательность гарантированно одинакова
 * на любой платформе и версии Kotlin, поэтому seed однозначно задаёт лабиринт
 * (нужно для «лабиринта дня», сравнения результатов и воспроизводимых тестов).
 */
class SplitMix64(seed: Long) {
    private var state: Long = seed

    fun nextLong(): Long {
        state += GOLDEN
        var z = state
        z = (z xor (z ushr 30)) * MIX1
        z = (z xor (z ushr 27)) * MIX2
        return z xor (z ushr 31)
    }

    /** Равномерно в [0, bound). Смещение по модулю пренебрежимо (31 бит на малые bound). */
    fun nextInt(bound: Int): Int {
        require(bound > 0)
        return ((nextLong() ushr 33) % bound).toInt()
    }

    /** Равномерно в [0, 1). */
    fun nextDouble(): Double = (nextLong() ushr 11) * (1.0 / (1L shl 53))

    fun nextDouble(from: Double, until: Double): Double = from + (until - from) * nextDouble()

    private companion object {
        const val GOLDEN = -0x61c8864680b583ebL // 0x9E3779B97F4A7C15
        const val MIX1 = -0x40a7b892e31b1a47L   // 0xBF58476D1CE4E5B9
        const val MIX2 = -0x6b2fb644ecceee15L   // 0x94D049BB133111EB
    }
}
