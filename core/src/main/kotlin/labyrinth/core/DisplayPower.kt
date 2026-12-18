package labyrinth.core

import kotlin.math.PI
import kotlin.math.pow

/**
 * Грубая ОЦЕНКА доли мощности OLED-экрана, которую «ест» картинка, относительно полностью белого экрана.
 * Мощность OLED примерно пропорциональна сумме линейной яркости субпикселей, причём синий дороже зелёного и красного.
 * Это модель для сравнения вариантов (цвет, яркость, число колец), а не измерение: истина — ток, который снимает tools\measure.ps1.
 */
object DisplayPower {
    /** Относительная «стоимость» субпикселей (типичная картина для AMOLED: синий наименее эффективен). */
    private const val WR = 1.0
    private const val WG = 0.85
    private const val WB = 1.6

    private fun lin(c8: Int): Double { val c = c8 / 255.0; return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4) }

    /** Стоимость одного пикселя цвета ARGB; белый = 1.0. */
    fun pixelCost(argb: Int): Double =
        (WR * lin((argb shr 16) and 0xFF) + WG * lin((argb shr 8) and 0xFF) + WB * lin(argb and 0xFF)) / (WR + WG + WB)

    /** Площадь стенок (px²) по осевым линиям: дуги и радиальные отрезки × толщина. Скругления концов и стыки не учтены. */
    fun wallArea(maze: Maze): Double =
        (maze.arcs.sumOf { it.radius * it.sweep } + maze.radials.sumOf { it.length }) * maze.wallThickness

    /**
     * Индекс 0…1: средняя стоимость пикселя экрана радиуса [screenRadius] при данной картинке
     * (верх стенки — самый яркий видимый слой, пол — [floorColor]).
     */
    fun mazeIndex(maze: Maze, wallColor: Int, floorColor: Int = 0xFF0E141A.toInt(), screenRadius: Double = 240.0): Double {
        val screen = PI * screenRadius * screenRadius
        val walls = wallArea(maze).coerceAtMost(PI * maze.outerEdgeRadius * maze.outerEdgeRadius)
        val floor = PI * maze.outerEdgeRadius * maze.outerEdgeRadius - walls
        return (walls * pixelCost(wallColor) + floor * pixelCost(floorColor)) / screen
    }
}
