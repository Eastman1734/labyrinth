package labyrinth.core

import kotlin.math.*
import kotlin.test.*

class LevelCatalogTest {
    @Test fun thirtyLevelsInSixTiers() {
        assertEquals(30, LevelCatalog.levels.size)
        for ((i, d) in LevelCatalog.levels.withIndex()) {
            assertEquals(i, d.index); assertEquals(i / 5, d.tier); assertEquals(i % 5, d.number)
            assertEquals(5 + d.tier, d.rings)
        }
        assertEquals("1-1", LevelCatalog.levels.first().label); assertEquals("6-5", LevelCatalog.levels.last().label)
        assertEquals(5, LevelCatalog.levels.first().rings); assertEquals(10, LevelCatalog.levels.last().rings)
        assertEquals(30, LevelCatalog.levels.map { it.seed }.toSet().size, "seed повторяются")
        assertEquals(LevelCatalog.levels[29], LevelCatalog.byIndex(99)); assertEquals(LevelCatalog.levels[0], LevelCatalog.byIndex(-5))
    }

    @Test fun difficultyRisesFromZeroToOne() {
        val d = LevelCatalog.levels.map { it.difficulty }
        assertEquals(0.0, d.first(), 0.0); assertEquals(1.0, d.last(), 0.0)
        for (i in 1 until d.size) assertTrue(d[i] > d[i - 1])
    }

    @Test fun tableMatchesTheSelectionRule() {
        // таблица зашита в код; если правило или генератор изменятся, тест покажет расхождение
        for (tier in 0 until LevelCatalog.TIERS) {
            val rule = LevelCatalog.selectForTier(tier).map { it.first }
            val table = LevelCatalog.levels.filter { it.tier == tier }.map { it.seed }
            assertEquals(rule, table, "ступень ${tier + 1}")
        }
    }

    @Test fun insideATierSolutionsGetLonger_andEveryLevelIsAValidMaze() {
        for (tier in 0 until LevelCatalog.TIERS) {
            val lens = LevelCatalog.levels.filter { it.tier == tier }.map { MazeGenerator.generate(it.spec()).solution.size }
            for (i in 1 until lens.size) assertTrue(lens[i] > lens[i - 1], "ступень ${tier + 1}: путь не растёт $lens")
        }
        for (def in LevelCatalog.levels) {
            val m = MazeGenerator.generate(def.spec())
            assertEquals(m.topology.cellCount - 1, m.openNext.count { it } + m.openIn.count { it }, def.label)
            assertTrue(m.distFromCenter.all { it >= 0 }, def.label)
            assertEquals(LevelCatalog.DESIGN_RADIUS, m.outerEdgeRadius, 1e-9)
        }
    }
}

class DifficultyPaletteTest {
    @Test fun knownHsvValues() {
        assertEquals(0xFFFF0000.toInt(), DifficultyPalette.hsv(0.0, 1.0, 1.0))
        assertEquals(0xFF00FF00.toInt(), DifficultyPalette.hsv(120.0, 1.0, 1.0))
        assertEquals(0xFF0000FF.toInt(), DifficultyPalette.hsv(240.0, 1.0, 1.0))
        assertEquals(0xFFFFFFFF.toInt(), DifficultyPalette.hsv(77.0, 0.0, 1.0))
    }

    @Test fun easyIsCoolAndHardIsRed() {
        val easy = DifficultyPalette.wallTop(0.0); val hard = DifficultyPalette.wallTop(1.0)
        assertTrue(DifficultyPalette.blue(easy) > DifficultyPalette.red(easy), "лёгкий уровень должен быть холодным")
        assertTrue(DifficultyPalette.red(hard) > DifficultyPalette.green(hard) + 60 && DifficultyPalette.red(hard) > DifficultyPalette.blue(hard) + 60, "сложный должен быть красным")
        assertTrue(DifficultyPalette.redness(DifficultyPalette.wallTop(0.9)) > DifficultyPalette.redness(DifficultyPalette.wallTop(0.1)))
    }

    @Test fun hueFallsMonotonicallyAndTopIsBrighterThanBase() {
        var prev = Double.MAX_VALUE
        for (i in 0..20) {
            val d = i / 20.0
            val h = DifficultyPalette.hue(d); assertTrue(h < prev); prev = h
            val top = DifficultyPalette.wallTop(d); val base = DifficultyPalette.wallBase(d)
            fun lum(c: Int) = 0.3 * DifficultyPalette.red(c) + 0.59 * DifficultyPalette.green(c) + 0.11 * DifficultyPalette.blue(c)
            assertTrue(lum(top) > lum(base) + 40, "d=$d")
        }
    }

    @Test fun lerpEndpointsAndMidpoint() {
        val a = 0xFF000000.toInt(); val b = 0xFFFFFFFF.toInt()
        assertEquals(a, DifficultyPalette.lerp(a, b, 0.0)); assertEquals(b, DifficultyPalette.lerp(a, b, 1.0))
        assertEquals(128, DifficultyPalette.red(DifficultyPalette.lerp(a, b, 0.5)))
    }
}

class ProgressTest {
    @Test fun recordsOnlyImprovements() {
        val p = Progress()
        assertTrue(p.record(3, 20_000)); assertFalse(p.record(3, 25_000)); assertTrue(p.record(3, 18_000))
        assertEquals(18_000, p.bestMs(3)); assertNull(p.bestMs(4)); assertEquals(1, p.completedCount())
    }

    @Test fun serializationRoundTripAndGarbageTolerance() {
        val p = Progress(); p.record(0, 12_300); p.record(7, 99_000); p.record(29, 1_500)
        val back = Progress.parse(p.serialize())
        assertEquals(p.serialize(), back.serialize()); assertEquals(99_000, back.bestMs(7))
        val dirty = Progress.parse("3:100,abc,5:x,99:100,-1:50,4:-7, 6 : 250 ,,::,7:")
        assertEquals(setOf(3), (0 until 30).filter { dirty.bestMs(it) != null }.toSet() - setOf(6))   // «6 : 250» с пробелами допустимо
        assertEquals(0, Progress.parse(null).completedCount()); assertEquals(0, Progress.parse("").completedCount())
    }

    @Test fun nextUnfinishedAndFormat() {
        val p = Progress(); assertEquals(0, p.nextUnfinished())
        p.record(0, 1000); p.record(1, 1000); assertEquals(2, p.nextUnfinished())
        for (i in 0 until 30) p.record(i, 1000); assertEquals(29, p.nextUnfinished())
        assertEquals("12.3 с", Progress.formatTime(12_345)); assertEquals("0.5 с", Progress.formatTime(500)); assertEquals("1:15.0", Progress.formatTime(75_000))
    }
}

class HapticPolicyTest {
    @Test fun onlyStrongImpactsAndAtTheMildestAmplitude() {
        val h = HapticPolicy(thresholdPxS = 700.0, strength = 1)
        assertEquals(0, h.onImpact(0, 699.0))
        assertEquals(20, h.onImpact(1000, 700.0))                          // самый слабый отклик на пороге
        assertEquals(45, h.onImpact(2000, 5000.0))                         // и в самом сильном ударе — потолок слабого диапазона
    }

    @Test fun cooldownPreventsBuzzingAlongAWall() {
        val h = HapticPolicy(thresholdPxS = 500.0, strength = 2, cooldownMs = 110)
        assertTrue(h.onImpact(1000, 900.0) > 0)
        assertEquals(0, h.onImpact(1050, 1500.0)); assertEquals(0, h.onImpact(1109, 1500.0))
        assertTrue(h.onImpact(1111, 1500.0) > 0)
    }

    @Test fun amplitudeGrowsWithImpactAndStrengthAndStaysInRange() {
        for (s in 1..5) {
            val h = HapticPolicy(thresholdPxS = 600.0, strength = s, cooldownMs = 0)
            var prev = 0
            for ((i, v) in listOf(600.0, 900.0, 1200.0, 1600.0, 2000.0, 3000.0).withIndex()) {
                val a = h.onImpact(i * 1000L, v); assertTrue(a in 1..255); assertTrue(a >= prev); prev = a
            }
        }
        fun weakest(s: Int) = HapticPolicy(700.0, s, 0).onImpact(0, 700.0)
        for (s in 2..5) assertTrue(weakest(s) > weakest(s - 1))
        assertEquals(weakest(5), HapticPolicy(700.0, 99, 0).onImpact(0, 700.0)); assertEquals(weakest(1), HapticPolicy(700.0, -3, 0).onImpact(0, 700.0))
    }

    @Test fun resetAllowsAnImmediatePulse() {
        val h = HapticPolicy(500.0, 2, 1000); assertTrue(h.onImpact(0, 900.0) > 0); assertEquals(0, h.onImpact(10, 900.0))
        h.reset(); assertTrue(h.onImpact(20, 900.0) > 0)
    }
}

class ChiptuneSynthTest {
    private val sr = ChiptuneSynth.SAMPLE_RATE
    private val pcm: ShortArray by lazy { ChiptuneSynth.render() }

    private fun rms(a: ShortArray, from: Int, to: Int): Double {
        var s = 0.0; for (i in from until to) s += a[i].toDouble() * a[i]; return sqrt(s / (to - from)) / 32767.0
    }
    private fun barRange(b: Int) = Pair((b * 1.875 * sr).toInt(), ((b + 1) * 1.875 * sr).toInt())

    @Test fun lengthIsExactlyThirtySeconds() {
        assertEquals(30.0, ChiptuneSynth.DURATION_S, 1e-12)
        assertEquals(30 * sr, pcm.size)
    }

    @Test fun deterministic() { assertTrue(pcm.contentEquals(ChiptuneSynth.render())) }

    @Test fun levelsAreSane_noClipping_noDc_hasFadeOut() {
        val peak = pcm.maxOf { abs(it.toInt()) } / 32767.0
        assertTrue(peak in 0.85..0.91, "пик $peak")
        val mean = pcm.sumOf { it.toDouble() } / pcm.size / 32767.0
        assertTrue(abs(mean) < 0.003, "постоянная составляющая $mean")
        val total = rms(pcm, 0, pcm.size)
        assertTrue(total in 0.04..0.35, "общая громкость RMS=$total (−28…−9 дБFS)")
        assertTrue(rms(pcm, pcm.size - (0.1 * sr).toInt(), pcm.size) < 0.15 * total, "в конце должно затухать")
    }

    @Test fun structureBuildsUp_everyBarAudible() {
        val rmsBars = (0 until 16).map { val (a, b) = barRange(it); rms(pcm, a, b) }
        for ((i, r) in rmsBars.withIndex()) assertTrue(r > 0.01, "такт ${i + 1} почти тихий: $r")
        assertTrue(rmsBars[6] > 1.5 * rmsBars[0], "тема A должна быть заметно плотнее вступления")
        assertTrue(rmsBars[15] < rmsBars[6], "финальный такт затухает")
    }

    @Test fun melodyIsInKeyAndOnChordTonesOnStrongBeats() {
        val scale = setOf(9, 11, 0, 2, 4, 5, 7, 8)            // ля натуральный минор + соль-диез (ми мажор в такте 11)
        var leadBars = 0
        for (bar in 0 until 16) {
            val notes = ChiptuneSynth.lead[bar]
            if (notes.isEmpty()) continue
            leadBars++
            assertEquals(8, notes.sumOf { it.second }, "такт ${bar + 1}: длительности не складываются в 8 восьмых")
            val first = notes.first().first
            assertTrue(first != 0 && first % 12 in ChiptuneSynth.chords[bar].pitchClasses, "такт ${bar + 1}: первая нота не из аккорда ${ChiptuneSynth.chords[bar].name}")
            for ((n, _) in notes) if (n != 0) {
                assertTrue(n % 12 in scale, "такт ${bar + 1}: нота $n вне тональности"); assertTrue(n in 60..90)
            }
        }
        assertEquals(14, leadBars)      // такты 3–16 (в 1–2 мелодии нет)
    }

    @Test fun chordsAreTheIntendedTriads() {
        assertEquals(16, ChiptuneSynth.chords.size)
        val expected = mapOf("Am" to setOf(9, 0, 4), "F" to setOf(5, 9, 0), "C" to setOf(0, 4, 7), "G" to setOf(7, 11, 2), "Dm" to setOf(2, 5, 9), "E" to setOf(4, 8, 11))
        for (c in ChiptuneSynth.chords) {
            for (i in 1 until c.arp.size) assertTrue(c.arp[i] > c.arp[i - 1], c.name)
            assertEquals(expected[c.name], c.pitchClasses, "арпеджио ${c.name} не из нот аккорда")
            assertTrue(c.bass % 12 in c.pitchClasses, "бас ${c.name} вне аккорда")
        }
        assertEquals(listOf("Am", "F", "C", "G", "Am", "F", "C", "G", "Dm", "Am", "E", "Am", "Am", "F", "G", "Am"), ChiptuneSynth.chords.map { it.name })
    }

    @Test fun toneGeneratorsHitTheRequestedPitch() {
        fun measure(kind: Int, hz: Double): Double {
            val buf = FloatArray(sr)                                    // 1 с
            ChiptuneSynth.addTone(buf, sr, 0.0, 0.8, hz, kind, 0.5, 1.0, 0.001, 0.0, 1.0, 0.01)
            var crossings = 0
            for (i in 1 until (0.8 * sr).toInt()) if (buf[i - 1] < 0f && buf[i] >= 0f) crossings++
            return crossings / 0.8
        }
        for (hz in listOf(220.0, 440.0, 880.0)) {
            assertEquals(hz, measure(0, hz), hz * 0.01, "импульс $hz")
            assertEquals(hz, measure(1, hz), hz * 0.01, "треугольник $hz")
        }
        assertEquals(440.0, ChiptuneSynth.midiToHz(69), 1e-9); assertEquals(261.6256, ChiptuneSynth.midiToHz(60), 1e-3)
    }

    @Test fun wavHeaderIsValid() {
        val w = ChiptuneSynth.toWav(ShortArray(100) { it.toShort() })
        assertEquals(44 + 200, w.size); assertEquals("RIFF", String(w, 0, 4)); assertEquals("WAVE", String(w, 8, 4)); assertEquals("data", String(w, 36, 4))
        assertEquals(22050, (w[24].toInt() and 0xFF) or ((w[25].toInt() and 0xFF) shl 8))
    }
}
