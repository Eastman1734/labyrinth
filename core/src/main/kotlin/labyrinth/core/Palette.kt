package labyrinth.core

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Цвет лабиринта по сложности d ∈ [0, 1]: от холодного серо-голубого (просто) через зелёный и жёлтый к красному (сложно).
 * Верх стенки светлый, основание тёмное (между ними цвета срезов). Цвета в формате ARGB (Int) без зависимостей от Android.
 */
object DifficultyPalette {
    private const val HUE_EASY = 205.0   // сине-голубой
    private const val HUE_HARD = 2.0     // красный

    fun hue(d: Double): Double = HUE_EASY + (HUE_HARD - HUE_EASY) * d.coerceIn(0.0, 1.0)

    /** Светлый верх стенки: насыщенность растёт с d, чтобы «лёгкие» уровни были бледными, а «тяжёлые» — яркими. */
    fun wallTop(d: Double): Int { val x = d.coerceIn(0.0, 1.0); return hsv(hue(x), 0.22 + 0.60 * x, 0.95) }

    /** Тёмное основание стенки. */
    fun wallBase(d: Double): Int { val x = d.coerceIn(0.0, 1.0); return hsv(hue(x), 0.55 + 0.20 * x, 0.30) }

    /** Цвет значка уровня в меню. */
    fun accent(d: Double): Int { val x = d.coerceIn(0.0, 1.0); return hsv(hue(x), 0.65 + 0.20 * x, 0.95) }

    /** Смесь двух ARGB-цветов, f ∈ [0, 1]. */
    fun lerp(a: Int, b: Int, f: Double): Int {
        fun ch(shift: Int): Int {
            val x = (a shr shift) and 0xFF; val y = (b shr shift) and 0xFF
            return (x + (y - x) * f).roundToInt().coerceIn(0, 255)
        }
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    fun red(c: Int) = (c shr 16) and 0xFF
    fun green(c: Int) = (c shr 8) and 0xFF
    fun blue(c: Int) = c and 0xFF

    /** HSV → ARGB; hue в градусах 0…360, s и v в [0, 1]. */
    fun hsv(h: Double, s: Double, v: Double): Int {
        val hh = ((h % 360.0) + 360.0) % 360.0 / 60.0
        val i = floor(hh).toInt()
        val f = hh - i
        val p = v * (1 - s); val q = v * (1 - s * f); val t = v * (1 - s * (1 - f))
        val (r, g, b) = when (i % 6) { 0 -> Triple(v, t, p); 1 -> Triple(q, v, p); 2 -> Triple(p, v, t); 3 -> Triple(p, q, v); 4 -> Triple(t, p, v); else -> Triple(v, p, q) }
        fun c(x: Double) = (x * 255).roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (c(r) shl 16) or (c(g) shl 8) or c(b)
    }

    /** «Краснота» цвета: R − (G+B)/2 в [0, 255]; растёт с d. Нужна тестам и для подбора акцентов. */
    fun redness(c: Int): Double = abs(red(c) - (green(c) + blue(c)) / 2.0)
}

/** Затемнение цвета (множитель яркости в пространстве sRGB, alpha сохраняется как непрозрачная). Экономит энергию OLED. */
fun DifficultyPalette.dim(color: Int, factor: Double): Int {
    val f = factor.coerceIn(0.0, 1.0)
    fun ch(shift: Int) = (((color shr shift) and 0xFF) * f).roundToInt().coerceIn(0, 255)
    return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
}
