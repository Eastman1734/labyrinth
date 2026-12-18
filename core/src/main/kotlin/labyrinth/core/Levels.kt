package labyrinth.core

/**
 * Каталог уровней: 6 ступеней × 5 уровней = 30. Ступень задаёт число колец (5…10), внутри ступени уровни расставлены
 * по возрастанию длины решения (чем длиннее путь от старта к центру, тем сложнее). Это отбор по правилу [selectForTier],
 * а таблица [TABLE] — его результат, зашитый в код: запуск мгновенный, а лабиринты не изменятся даже при смене платформы
 * или версии (тест пересчитывает правило и сверяет с таблицей).
 */
data class LevelDef(
    /** Сквозной номер, 0…29 (у уровней «Супер-игры» — 29, в прогресс кампании они не пишутся). */
    val index: Int,
    /** Ступень 0…5. */
    val tier: Int,
    /** Номер внутри ступени 0…4. */
    val number: Int,
    val rings: Int,
    val seed: Long,
    /** 0 — уровень кампании; ≥1 — номер уровня в «Супер-игре» (бесконечный режим). */
    val superIndex: Int = 0,
    /** Вес тангенциальных шагов генератора (у кампании 3.0; у «Супер-игры» варьируется для разнообразия). */
    val bias: Double = 3.0,
) {
    val isSuper: Boolean get() = superIndex > 0

    /** Подпись для меню: «3-2»; в «Супер-игре» — «∞7». */
    val label: String get() = if (isSuper) "∞$superIndex" else "${tier + 1}-${number + 1}"

    /** Сложность 0.0…1.0 (линейно по номеру) — задаёт цвет лабиринта от холодного к красному; «Супер-игра» — всегда 1.0 (красный). */
    val difficulty: Double get() = if (isSuper) 1.0 else index / (LevelCatalog.COUNT - 1).toDouble()

    fun spec(outerRadiusPx: Double = LevelCatalog.DESIGN_RADIUS): MazeSpec =
        MazeSpec.proportional(rings, seed, outerRadiusPx).copy(tangentialBias = bias)
}

/**
 * «Супер-игра»: бесконечная последовательность лабиринтов на самом высоком уровне сложности (10 колец, как у 6-й ступени
 * кампании; больше — шарик перестаёт помещаться в проходы). Уровень n детерминирован по seed забега: для каждого уровня
 * из [CANDIDATES] кандидатов берётся тот, где путь от старта до цели самый длинный, а вес тангенциальных шагов
 * меняется (1.5…3.5) — лабиринты то с длинными кольцевыми коридорами, то с более «ветвистыми» тупиками.
 */
object SuperMode {
    const val RINGS = 10
    const val CANDIDATES = 8

    fun level(runSeed: Long, n: Int): LevelDef {
        require(n >= 1) { "номер уровня с 1" }
        val rng = SplitMix64(runSeed * 1_000_003L + n)
        var bestSeed = 0L; var bestBias = 3.0; var bestLen = -1
        repeat(CANDIDATES) {
            val seed = rng.nextLong() and 0x7FFFFFFFL
            val bias = 1.5 + rng.nextInt(5) * 0.5
            val len = MazeGenerator.generate(MazeSpec.proportional(RINGS, seed, LevelCatalog.DESIGN_RADIUS).copy(tangentialBias = bias)).solution.size
            if (len > bestLen) { bestLen = len; bestSeed = seed; bestBias = bias }
        }
        return LevelDef(index = LevelCatalog.COUNT - 1, tier = LevelCatalog.TIERS - 1, number = LevelCatalog.PER_TIER - 1,
            rings = RINGS, seed = bestSeed, superIndex = n, bias = bestBias)
    }
}

object LevelCatalog {
    const val TIERS = 6
    const val PER_TIER = 5
    const val COUNT = TIERS * PER_TIER
    const val FIRST_RINGS = 5
    const val CANDIDATES = 48
    /** Расчётный радиус лабиринта (экран 480 → запас 16 px под сдвиг стенок при параллаксе). */
    const val DESIGN_RADIUS = 224.0

    /** Зашитый результат [selectForTier]: seed по уровням, подряд по 5 на ступень. */
    private val TABLE = longArrayOf(
        1023L, 1001L, 1012L, 1040L, 1005L,
        2005L, 2007L, 2000L, 2038L, 2022L,
        3041L, 3046L, 3007L, 3042L, 3030L,
        4015L, 4036L, 4033L, 4046L, 4004L,
        5008L, 5018L, 5003L, 5019L, 5017L,
        6000L, 6047L, 6044L, 6027L, 6009L,
    )

    val levels: List<LevelDef> = List(COUNT) { i ->
        val tier = i / PER_TIER
        LevelDef(index = i, tier = tier, number = i % PER_TIER, rings = FIRST_RINGS + tier, seed = TABLE[i])
    }

    fun byIndex(i: Int): LevelDef = levels[i.coerceIn(0, COUNT - 1)]

    /** Кольца ступени. */
    fun ringsForTier(tier: Int): Int = FIRST_RINGS + tier

    /** Правило отбора (используется для построения [TABLE] и в тесте): среди [CANDIDATES] seed берём 5 равномерно по длине решения. */
    fun selectForTier(tier: Int): List<Pair<Long, Int>> {
        val rings = ringsForTier(tier)
        val candidates = (0 until CANDIDATES).map { i ->
            val seed = 1000L * (tier + 1) + i
            val maze = MazeGenerator.generate(MazeSpec.proportional(rings, seed, DESIGN_RADIUS))
            Pair(seed, maze.solution.size)
        }.sortedWith(compareBy({ it.second }, { it.first }))
        return (0 until PER_TIER).map { j -> candidates[((2 * j + 1) * CANDIDATES) / (2 * PER_TIER)] }
    }
}
