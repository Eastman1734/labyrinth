package labyrinth.core

/**
 * Параметры лабиринта. Все длины в пикселях экрана (на Ultra 480×480, круглый).
 * Система координат ядра: начало — центр лабиринта, x вправо, y ВВЕРХ (как у датчиков Android),
 * угол растёт против часовой стрелки. Рендер переворачивает y.
 *
 * Раскладка по радиусу: центральный диск (цель) радиуса ringWidth, затем [rings] колец коридоров
 * шириной ringWidth. Осевые линии стенок лежат на радиусах k·ringWidth, k = 1..rings+1
 * (k = rings+1 — внешняя стенка). Толщина стенки — wallThicknessPx.
 */
data class MazeSpec(
    val rings: Int,
    val outerRadiusPx: Double,
    val wallThicknessPx: Double,
    val ballRadiusPx: Double,
    val seed: Long,
    /** Вес «тангенциального» шага (вдоль кольца) относительно радиального. >1 даёт длинные кольцевые коридоры, как на фото. */
    val tangentialBias: Double = 3.0,
    /** Минимальная свободная ширина прохода в диаметрах шарика (запас, чтобы шарик не застревал). */
    val minClearance: Double = 1.5,
    /** Ячейка делится на две, если её средняя дуга шире этого числа ширин кольца (и деление не сужает проход ниже минимума). */
    val maxCellArcInRingWidths: Double = 1.8,
) {
    val ringWidthPx: Double get() = (outerRadiusPx - wallThicknessPx / 2) / (rings + 1)
    val corridorWidthPx: Double get() = ringWidthPx - wallThicknessPx
    /** Минимальная длина дуги ячейки по осевой линии внутренней границы: толщина стенки + проход. */
    val minArcPx: Double get() = wallThicknessPx + minClearance * 2 * ballRadiusPx

    init {
        require(rings in 1..20) { "rings must be in 1..20, got $rings" }
        require(wallThicknessPx > 0 && ballRadiusPx > 0)
        require(corridorWidthPx >= minClearance * 2 * ballRadiusPx - 1e-9) {
            "Коридор ${"%.2f".format(corridorWidthPx)} px уже, чем шарик×${minClearance}: " +
                "уменьшите число колец, шарик или толщину стенки"
        }
        // Допущение широкой фазы коллизий: шарик у границы касается стенок максимум соседних колец.
        require(ballRadiusPx + wallThicknessPx / 2 < ringWidthPx) { "Шарик не помещается в кольцо" }
    }

    companion object {
        /**
         * Пропорции по ширине кольца w: толщина стенки 0.16·w, радиус шарика 0.27·w
         * (диаметр 0.54·w при проходе 0.84·w → запас ≈1.55). Для 8 колец на 228 px: w≈25 px, t≈4 px, r≈6.8 px.
         */
        fun proportional(rings: Int, seed: Long, outerRadiusPx: Double = 228.0): MazeSpec {
            val w = outerRadiusPx / (rings + 1 + 0.08)
            return MazeSpec(
                rings = rings,
                outerRadiusPx = outerRadiusPx,
                wallThicknessPx = 0.16 * w,
                ballRadiusPx = 0.27 * w,
                seed = seed,
            )
        }
    }
}
