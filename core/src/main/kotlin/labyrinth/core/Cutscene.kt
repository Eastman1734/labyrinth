package labyrinth.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Финальный мультик (20 секунд — ровно длина победной музыки): герой-шарик в сафари-шляпе выходит из ворот лабиринта
 * на рассвете и идёт по африканской саванне — мимо акаций, баобаба, жирафов и слона, под восходящим солнцем;
 * в конце останавливается и прыгает от радости под конфетти.
 *
 * Рисуется кодом на сетке 96×96 «больших пикселей» (на экране 480×480 — масштаб ×5, без сглаживания). Кадр — чистая функция
 * времени: [render] детерминирован, поэтому его можно проверять тестами и смотреть без часов. Никаких растровых ассетов.
 */
object Cutscene {
    const val W = 96
    const val H = 96
    const val DURATION_S = 20.0
    private const val HORIZON = 62
    private const val GROUND = 84               // линия, на которой стоят ноги героя

    // ---- время ---------------------------------------------------------------------------------------------------

    /** Сдвиг камеры (px мира): стоит 3 с, плавно разгоняется до 16 px/с, идёт, плавно тормозит к 17-й секунде. */
    fun cameraX(t: Double): Double {
        val v = 16.0
        return when {
            t <= 3.0 -> 0.0
            t <= 5.0 -> v * (t - 3.0) * (t - 3.0) / 4.0
            t <= 15.5 -> 16.0 + v * (t - 5.0)
            t <= 17.0 -> { val tau = t - 15.5; 184.0 + v * (tau - tau * tau / 3.0) }
            else -> 196.0
        }
    }

    /** Экранный x героя: выходит из ворот (0.8–3.0 с), дальше стоит на месте, камера едет за ним. */
    fun heroScreenX(t: Double): Double = 22.0 + 14.0 * ((t - 0.8) / 2.2).coerceIn(0.0, 1.0)

    private fun smooth(x: Double): Double { val c = x.coerceIn(0.0, 1.0); return c * c * (3 - 2 * c) }
    private fun hash(n: Int): Double { var x = n * 374761393 + 668265263; x = (x xor (x ushr 13)) * 1274126177; x = x xor (x ushr 16); return (x and 0xFFFF) / 65535.0 }

    // ---- палитра -------------------------------------------------------------------------------------------------

    private fun rgb(hex: Int) = (0xFF shl 24) or hex
    private fun mix(a: Int, b: Int, f: Double) = DifficultyPalette.lerp(a, b, f.coerceIn(0.0, 1.0))
    private val HERO = rgb(0xFF7A1A); private val HERO_D = rgb(0xD2570A); private val HERO_H = rgb(0xFFD9B0)
    private val HAT = rgb(0xD9B26F); private val HAT_D = rgb(0xA47E3F); private val LEG = rgb(0x6B4423)
    private val WHITE = rgb(0xFFFFFF); private val INK = rgb(0x1B1B22)
    private val STONE = rgb(0xE3CDA4); private val STONE_D = rgb(0xB79B6E); private val DARK_IN = rgb(0x1A120C)

    // ---- холст -----------------------------------------------------------------------------------------------------

    private class Pix(val buf: IntArray) {
        fun set(x: Int, y: Int, c: Int) { if (x in 0 until W && y in 0 until H) buf[y * W + x] = c }
        fun get(x: Int, y: Int): Int = if (x in 0 until W && y in 0 until H) buf[y * W + x] else 0
        fun blend(x: Int, y: Int, c: Int, a: Double) { if (x in 0 until W && y in 0 until H) buf[y * W + x] = DifficultyPalette.lerp(buf[y * W + x], c, a) }
        fun rect(x: Int, y: Int, w: Int, h: Int, c: Int) { for (j in y until y + h) for (i in x until x + w) set(i, j, c) }
        fun ellipse(cx: Double, cy: Double, rx: Double, ry: Double, c: Int) {
            for (j in floor(cy - ry).toInt()..floor(cy + ry).toInt()) for (i in floor(cx - rx).toInt()..floor(cx + rx).toInt()) {
                val dx = (i + 0.5 - cx) / rx; val dy = (j + 0.5 - cy) / ry
                if (dx * dx + dy * dy <= 1.0) set(i, j, c)
            }
        }
    }

    /** ASCII-спрайт: «.» — прозрачно, остальные символы — цвета из [pal]. Все строки одной длины (проверяется при создании). */
    private class Sprite(rows: List<String>, private val pal: Map<Char, Int>) {
        val h = rows.size; val w = rows[0].length
        private val data = rows
        init { for (r in rows) require(r.length == w) { "спрайт: строки разной длины («$r»)" } ; for (r in rows) for (ch in r) require(ch == '.' || pal.containsKey(ch)) { "нет цвета для '$ch'" } }
        fun draw(p: Pix, x: Int, y: Int, flip: Boolean = false) {
            for (j in 0 until h) for (i in 0 until w) {
                val ch = data[j][if (flip) w - 1 - i else i]
                if (ch != '.') p.set(x + i, y + j, pal.getValue(ch))
            }
        }
    }

    private val HERO_PAL = mapOf('O' to HERO, 'o' to HERO_D, 'h' to HERO_H, 'W' to WHITE, 'K' to INK, 'T' to HAT, 't' to HAT_D, 'L' to LEG)
    private val HERO_BODY = listOf(
        "...tTTt...",
        ".tTTTTTTt.",
        "..OOOOOO..",
        ".OhhOOOOOo",
        "OOOWKOWKOo",
        "OOOOOOOOOo",
        "OOOOOOOOoo",
        ".OOOOOOooo",
        "..oooooo..",
    )
    private val LEGS_WALK_A = listOf("..L....L..", ".LL....LL.")
    private val LEGS_WALK_B = listOf("...L..L...", "..LL..LL..")
    private val LEGS_JUMP = listOf("..LL..LL..", "..........")
    private val HERO_WALK_A = Sprite(HERO_BODY + LEGS_WALK_A, HERO_PAL)
    private val HERO_WALK_B = Sprite(HERO_BODY + LEGS_WALK_B, HERO_PAL)
    private val HERO_JUMP = Sprite(HERO_BODY + LEGS_JUMP, HERO_PAL)
    private val BIRD_UP = Sprite(listOf("K...K", ".K.K.", "..K.."), mapOf('K' to INK))
    private val BIRD_DOWN = Sprite(listOf("..K..", ".K.K.", "K...K"), mapOf('K' to INK))

    // ---- кадр -------------------------------------------------------------------------------------------------------

    /** Рисует кадр момента [t] (секунды; вне 0…20 зажимается) в [out] — W×H пикселей ARGB без прозрачности. */
    fun render(t: Double, out: IntArray) {
        require(out.size == W * H)
        val p = Pix(out)
        val tt = t.coerceIn(0.0, DURATION_S)
        val day = smooth(tt / 16.0)                          // 0 — предрассветная заря, 1 — день
        val cam = cameraX(tt)

        sky(p, tt, day)
        stars(p, tt, day)
        sun(p, tt, day)
        clouds(p, tt, cam, day)
        mountains(p, cam, day)
        hills(p, cam, day)
        ground(p, day)
        baobab(p, cam, day)
        acacias(p, cam, day)
        animals(p, tt, cam, day)
        gate(p, cam)
        foreground(p, tt, cam, day)
        hero(p, tt)
        birds(p, tt)
        confetti(p, tt)

        if (tt < 0.8) for (i in out.indices) out[i] = DifficultyPalette.lerp(out[i], rgb(0), 1.0 - tt / 0.8)   // выход из темноты
    }

    private fun sky(p: Pix, t: Double, day: Double) {
        val top = mix(rgb(0x1B1E4B), rgb(0x4FA3E0), day); val hor = mix(rgb(0xE8825A), rgb(0xBFE3F5), day)
        val glow = rgb(0xFFB347)
        for (y in 0 until HORIZON) {
            val f = y / HORIZON.toDouble()
            var c = mix(top, hor, f * f)
            val g = (1.0 - day) * exp(-(HORIZON - y) / 9.0) * 0.55            // тёплое зарево у горизонта на рассвете
            c = mix(c, glow, g)
            for (x in 0 until W) p.set(x, y, c)
        }
    }

    private fun stars(p: Pix, t: Double, day: Double) {
        if (day > 0.4) return
        for (i in 0 until 26) {
            val x = (hash(i * 3) * W).toInt(); val y = (hash(i * 3 + 1) * 36).toInt()
            val tw = if (((t * 2.5 + i) % 2.0) < 1.0) 1.0 else 0.45
            p.blend(x, y, WHITE, (1.0 - day / 0.4) * tw)
        }
    }

    private fun sun(p: Pix, t: Double, day: Double) {
        val cx = 68.0; val cy = 70.0 + (24.0 - 70.0) * smooth(t / 19.0)
        val col = mix(rgb(0xFF8A3A), rgb(0xFFF1A8), smooth(t / 14.0))
        for (y in 0 until HORIZON) for (x in 0 until W) {
            val d = sqrt((x + 0.5 - cx) * (x + 0.5 - cx) + (y + 0.5 - cy) * (y + 0.5 - cy))
            if (d <= 7.0) p.set(x, y, col)
            else if (d <= 13.0) p.blend(x, y, col, 0.28 * (1.0 - (d - 7.0) / 6.0))
        }
    }

    private fun clouds(p: Pix, t: Double, cam: Double, day: Double) {
        val c = mix(rgb(0xF3A6A0), rgb(0xFFFFFF), day)
        for ((i, y) in listOf(14, 26, 20).withIndex()) {
            val wx = (i * 83 + 20 - t * (1.5 + i * 0.4) - cam * 0.06)
            val x = (((wx % 140) + 140) % 140) - 24
            p.ellipse(x, y.toDouble(), 9.0, 2.6, c); p.ellipse(x + 6, y - 2.0, 6.0, 2.6, c); p.ellipse(x - 6, y - 1.0, 5.0, 2.0, c)
        }
    }

    private fun mountainHeight(u: Double): Double {
        val a = ((u % 240) + 240) % 240
        val massif = 25.0 * smooth((46 - abs(a - 90)) / 34.0)          // плавный купол с плоской вершиной (как Килиманджаро)
        val hill = 13.0 * smooth((34 - abs(a - 190)) / 26.0)
        return maxOf(massif, hill)
    }

    private fun mountains(p: Pix, cam: Double, day: Double) {
        val lit = mix(rgb(0x6A5B98), rgb(0x9DB4D6), day); val shade = mix(rgb(0x4A3F72), rgb(0x7088AE), day)
        val snow = mix(rgb(0xF6C9C0), WHITE, day); val snowShade = mix(rgb(0xD9A9B0), rgb(0xDCE8F4), day)
        for (x in 0 until W) {
            val wx = x + cam * 0.05
            val h = mountainHeight(wx).toInt()
            val rightSide = ((wx % 240) + 240) % 240 > 96.0                 // правый склон в тени (солнце слева)
            for (y in HORIZON - h until HORIZON) {
                val depth = y - (HORIZON - h)
                val onSnow = h >= 20 && (depth < 4 || (depth < 8 && (x * 3 + y) % 5 == 0))
                p.set(x, y, if (onSnow) (if (rightSide) snowShade else snow) else if (rightSide) shade else lit)
            }
        }
    }

    private fun hills(p: Pix, cam: Double, day: Double) {
        val c = mix(rgb(0x4A4A3A), rgb(0x6B8E4E), day)
        for (x in 0 until W) {
            val wx = x + cam * 0.15
            val h = (7 + 4 * sin(wx * 0.07) + 2.5 * sin(wx * 0.19)).toInt()
            for (y in HORIZON - h until HORIZON + 2) p.set(x, y, c)
        }
    }

    private fun ground(p: Pix, day: Double) {
        val far = mix(rgb(0xA8703A), rgb(0xD9A441), day); val near = mix(rgb(0x7A4A25), rgb(0xB5772F), day)
        for (y in HORIZON until H) { val c = mix(far, near, (y - HORIZON) / (H - HORIZON.toDouble())); for (x in 0 until W) p.set(x, y, c) }
    }

    private fun tree(p: Pix, x: Int, base: Int, scale: Int, leaf: Int) {
        val trunk = rgb(0x4A2F1A)
        p.rect(x, base - 6 * scale, scale, 6 * scale, trunk)                              // ствол
        p.rect(x - scale, base - 8 * scale, scale, scale * 2, trunk); p.rect(x + scale, base - 8 * scale, scale, scale * 2, trunk)   // развилка
        p.ellipse(x + scale / 2.0, base - 9.5 * scale, 7.0 * scale, 2.2 * scale, leaf)    // плоская крона акации
        p.ellipse(x - 3.0 * scale, base - 8.5 * scale, 3.5 * scale, 1.6 * scale, leaf)
    }

    private fun acacias(p: Pix, cam: Double, day: Double) {
        val leaf = mix(rgb(0x2A2A3E), rgb(0x3E7D32), day)
        for (wx in listOf(8, 58, 112, 150, 205)) {
            val x = ((wx - cam * 0.35) % 260).toInt().let { if (it < -20) it + 260 else it }
            if (x in -16..W + 16) tree(p, x, 70, 2, leaf)
        }
    }

    private fun baobab(p: Pix, cam: Double, day: Double) {
        val x = (96 - ((cam * 0.4) % 400)).toInt().let { if (it < -20) it + 400 else it } + 40
        if (x < -16 || x > W + 16) return
        val trunk = mix(rgb(0x5A4636), rgb(0x8A6B49), day); val leaf = mix(rgb(0x2A2A3E), rgb(0x4A8F3A), day)
        p.rect(x - 4, 52, 9, 19, trunk); p.rect(x - 5, 66, 11, 5, trunk); p.rect(x - 3, 48, 7, 4, trunk)
        p.rect(x - 9, 47, 3, 2, trunk); p.rect(x + 7, 46, 3, 2, trunk); p.rect(x - 7, 48, 3, 4, trunk); p.rect(x + 5, 47, 3, 5, trunk)
        for ((dx, dy) in listOf(-9 to 44, -2 to 42, 6 to 43, 10 to 44, -6 to 45)) p.ellipse(x + dx.toDouble(), dy.toDouble(), 3.5, 2.2, leaf)
    }

    private fun giraffe(p: Pix, x: Int, feet: Int, step: Boolean, day: Double) {
        val skin = mix(rgb(0xB88A2E), rgb(0xE8B33C), day); val spot = rgb(0x8A5A1E)
        val l = if (step) 1 else 0
        p.rect(x + 1, feet - 8, 1, 8 - l, skin); p.rect(x + 3, feet - 8, 1, 8 + l - 1, skin)
        p.rect(x + 9, feet - 8, 1, 8 + l - 1, skin); p.rect(x + 11, feet - 8, 1, 8 - l, skin)             // ноги
        p.rect(x, feet - 14, 13, 6, skin)                                                                  // туловище
        p.rect(x + 11, feet - 27, 3, 14, skin)                                                             // шея
        p.rect(x + 12, feet - 30, 5, 3, skin); p.set(x + 13, feet - 32, spot); p.set(x + 15, feet - 32, spot); p.set(x + 16, feet - 29, INK)  // голова, рожки, глаз
        p.rect(x - 2, feet - 13, 2, 1, spot); p.set(x - 3, feet - 12, spot)                                // хвост
        for ((sx, sy) in listOf(2 to 12, 6 to 13, 9 to 11, 4 to 10, 11 to 20, 12 to 24, 11 to 17)) p.rect(x + sx, feet - sy, 2, 2, spot)
    }

    private fun elephant(p: Pix, x: Int, feet: Int, step: Boolean, day: Double) {
        val skin = mix(rgb(0x6A6A78), rgb(0x9A9AA6), day); val dark = mix(rgb(0x4A4A58), rgb(0x74747F), day)
        val l = if (step) 1 else 0
        p.rect(x + 2, feet - 5, 3, 5 - l, dark); p.rect(x + 7, feet - 5, 3, 4 + l, dark); p.rect(x + 12, feet - 5, 3, 5 - l, dark); p.rect(x + 16, feet - 5, 3, 4 + l, dark)
        p.ellipse(x + 10.0, feet - 10.0, 10.0, 5.5, skin)                                                  // туловище
        p.ellipse(x + 19.5, feet - 12.0, 4.0, 4.5, skin)                                                   // голова
        p.rect(x + 22, feet - 11, 2, 7, skin); p.rect(x + 23, feet - 5, 2, 2, skin)                        // хобот
        p.set(x + 20, feet - 13, INK); p.rect(x + 22, feet - 8, 2, 1, WHITE)                               // глаз и бивень
        p.ellipse(x + 16.0, feet - 12.0, 2.5, 3.5, dark)                                                   // ухо
        p.rect(x - 1, feet - 12, 1, 4, dark)                                                               // хвост
    }

    private fun animals(p: Pix, t: Double, cam: Double, day: Double) {
        val step = (t * 3.0).toInt() % 2 == 0
        val gx1 = (70 + t * 2.5 - cam * 0.5).toInt(); val gx2 = (210 + t * 2.0 - cam * 0.5).toInt(); val ex = (140 + t * 1.5 - cam * 0.5).toInt()
        for (x in listOf(gx1, gx2)) if (x in -20..W + 20) giraffe(p, x, 70, step, day)
        if (ex in -28..W + 28) elephant(p, ex, 72, step, day)
    }

    /** Брусчатый лабиринтный бастион и ворота, из которых выходит герой; уезжает влево вместе с камерой. */
    private fun gate(p: Pix, cam: Double) {
        val ox = -cam.toInt()
        if (ox < -50) return
        for (y in 48 until GROUND + 1) for (x in 0..34) {
            val row = (y - 48) / 4
            val brickShift = if (row % 2 == 0) 0 else 4
            val mortar = (y - 48) % 4 == 3 || (x + brickShift) % 8 == 7
            p.set(ox + x, y, if (mortar) STONE_D else STONE)
        }
        p.rect(ox + 12, 60, 14, GROUND + 1 - 60, STONE_D)                                                 // косяк
        p.ellipse(ox + 19.0, 60.0, 7.0, 7.0, STONE_D)
        p.rect(ox + 14, 62, 10, GROUND + 1 - 62, DARK_IN); p.ellipse(ox + 19.0, 62.0, 5.0, 5.5, DARK_IN)  // тёмный проём
    }

    private fun foreground(p: Pix, t: Double, cam: Double, day: Double) {
        val band = mix(rgb(0x5A3A1E), rgb(0x9A6A2C), day)
        for (y in 80 until H) for (x in 0 until W) p.set(x, y, band)
        val g1 = mix(rgb(0x6B6B2A), rgb(0xA6B83A), day); val g2 = mix(rgb(0x7A5A22), rgb(0xD1B84A), day)
        var wx = 0
        while (wx < 400) {
            val x = (wx - cam).toInt()
            if (x in -4..W + 4) {
                val h = 3 + (hash(wx) * 4).toInt(); val sway = (sin(t * 2.0 + wx) * 0.9).toInt()
                p.rect(x, 80 - h + 3, 1, h, g1); p.rect(x + 1 + sway / 2, 80 - h + 2, 1, h, g2); p.rect(x + 2, 80 - h + 4, 1, h - 1, g1)
            }
            wx += 5 + (hash(wx + 7) * 4).toInt()
        }
        for (i in 0 until 14) {                                                                              // камешки на тропе
            val x = (((hash(i + 40) * 300 - cam) % 300 + 300) % 300).toInt() - 20; p.set(x, 90 + (hash(i + 90) * 5).toInt(), mix(band, WHITE, 0.25))
        }
    }

    private fun hero(p: Pix, t: Double) {
        if (t < 0.8) return
        val x = heroScreenX(t).toInt() - 5
        val moving = t < 17.0
        var y = GROUND - 11
        val sprite = when {
            t >= 17.2 -> { val ph = ((t - 17.2) % 0.8) / 0.8; val hop = abs(sin(PI * ph)) * 7; y -= hop.toInt(); if (hop > 1.0) HERO_JUMP else HERO_WALK_B }
            !moving -> HERO_WALK_B
            else -> { val a = (t * 5.0).toInt() % 2 == 0; if (!a) y -= 1; if (a) HERO_WALK_A else HERO_WALK_B }
        }
        sprite.draw(p, x, y)
    }

    private fun birds(p: Pix, t: Double) {
        if (t < 3.5) return
        for (i in 0 until 4) {
            val x = (((60 + i * 21 - (t - 3.5) * (6 + i)) % 140) + 140) % 140 - 20
            val y = (16 + i * 7 + 2 * sin(t * 1.7 + i)).toInt()
            (if (((t * 4 + i) % 2.0) < 1.0) BIRD_UP else BIRD_DOWN).draw(p, x.toInt(), y)
        }
    }

    private fun confetti(p: Pix, t: Double) {
        if (t < 17.0) return
        val colors = listOf(rgb(0xFF7A1A), rgb(0xFFD54F), rgb(0x4FC3F7), rgb(0xE05CFF), rgb(0x7CFC6A), WHITE)
        val s = t - 17.0
        for (i in 0 until 46) {
            val x = (hash(i * 5) * W).toInt() + (sin(s * 3 + i) * 2).toInt()
            val y = (((hash(i * 5 + 1) * -40 + s * (14 + hash(i * 5 + 2) * 16)) % 110) - 6).toInt()
            val c = colors[i % colors.size]
            p.set(x, y, c); if (i % 3 == 0) p.set(x + 1, y, c)
        }
    }
}
