package labyrinth.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Текст на круглом экране. Доступная ширина строки зависит от высоты: на расстоянии dy от центра круга радиуса R
 * хорда равна 2·√(R² − dy²), у края она в разы короче, чем в середине. Поэтому кегль подбирается для каждой строки
 * отдельно по её положению: самый дальний от центра край текста (верх или низ) должен лежать в круге с запасом [margin].
 * Все единицы — пиксели экрана; координаты по вертикали — от центра круга (вниз положительно).
 */
object RoundText {
    /** Высота букв над базовой линией и подпись снизу в долях кегля (кириллица с выносными элементами; иероглифы CJK выше латиницы — до ~0.88 em). */
    const val ASCENT = 0.90
    const val DESCENT = 0.24

    class Fit(val size: Double, val fits: Boolean, val width: Double, val allowed: Double)

    fun halfChord(radius: Double, dy: Double): Double = if (abs(dy) >= radius) 0.0 else sqrt(radius * radius - dy * dy)

    /** Ширина, доступная строке с базовой линией на [baselineDy] от центра при кегле [size]; [extra] — место под значки/отступы. */
    fun allowedWidth(radius: Double, baselineDy: Double, size: Double, margin: Double, extra: Double = 0.0): Double {
        val farthest = max(abs(baselineDy - ASCENT * size), abs(baselineDy + DESCENT * size))
        return max(0.0, 2.0 * halfChord(radius - margin, farthest) - extra)
    }

    /**
     * Наибольший кегль в [minSize, maxSize], при котором строка (ширина [widthAt] кегля) помещается.
     * Если даже [minSize] не помещается — fits = false (строка у самого края круга; рисовать её не нужно или резать).
     */
    fun fit(radius: Double, baselineDy: Double, maxSize: Double, minSize: Double, margin: Double, extra: Double,
            widthAt: (Double) -> Double): Fit {
        var size = maxSize
        repeat(8) {
            val w = widthAt(size)
            val a = allowedWidth(radius, baselineDy, size, margin, extra)
            if (w <= a) return Fit(size, true, w, a)
            if (size <= minSize) return Fit(size, false, w, a)
            size = max(minSize, size * (a / w).coerceAtLeast(0.0) * 0.99)
        }
        val w = widthAt(size); val a = allowedWidth(radius, baselineDy, size, margin, extra)
        return Fit(size, w <= a, w, a)
    }
}

/**
 * Макет списков-меню данными (в единицах u = сторона экрана / 480): общий для приложения и для проверки текста на
 * круглом экране, чтобы они не расходились.
 */
object MenuLayout {
    enum class Kind { HEADER, ROW, STEPPER }
    enum class Role { HEADER, ROW_LABEL, ROW_SUB, STEP_LABEL, STEP_VALUE }

    /** Строка текста внутри элемента: смещение базовой линии от середины элемента, максимальный и минимальный кегль. */
    class Line(val role: Role, val baselineOffset: Double, val maxSize: Double, val minSize: Double)

    const val TITLE_BASELINE_FRAC = 0.13      // доля высоты экрана
    const val TITLE_MAX = 40.0
    const val TITLE_MIN = 22.0
    const val LIST_TOP_FRAC = 0.20
    const val LIST_BOTTOM_FRAC = 0.85
    /** Запас от кромки экрана до текста (рамка часов съедает несколько пикселей + сглаживание). */
    const val EDGE_MARGIN = 14.0
    /** Место под цветную точку слева от подписи уровня (точка + отступы с обеих сторон, чтобы строка оставалась симметричной). */
    const val DOT_EXTRA = 74.0
    /** Зона у верхней и нижней кромки списка (в u), где строки плавно гаснут вместо жёсткой обрезки. */
    const val FADE_ZONE = 24.0

    fun rowHeight(kind: Kind, hasSub: Boolean): Double = when (kind) {
        Kind.HEADER -> 62.0
        Kind.ROW -> if (hasSub) 108.0 else 94.0
        Kind.STEPPER -> 128.0
    }

    fun lines(kind: Kind, hasSub: Boolean): List<Line> = when (kind) {
        Kind.HEADER -> listOf(Line(Role.HEADER, 10.0, 29.0, 16.0))
        Kind.ROW -> if (hasSub) listOf(Line(Role.ROW_LABEL, -6.0, 40.0, 22.0), Line(Role.ROW_SUB, 36.0, 29.0, 16.0))
                    else listOf(Line(Role.ROW_LABEL, 14.0, 40.0, 22.0))
        Kind.STEPPER -> listOf(Line(Role.STEP_LABEL, -22.0, 29.0, 16.0), Line(Role.STEP_VALUE, 30.0, 42.0, 22.0))
    }
}
