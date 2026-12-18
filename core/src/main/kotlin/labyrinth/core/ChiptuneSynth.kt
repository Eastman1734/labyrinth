package labyrinth.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 8-битный синтезатор в стиле NES, нотами в коде. Каналы: импульсная мелодия (скважность 50%), импульсное арпеджио (25%),
 * треугольный бас (+ тихая октава квадратом, чтобы бас был слышен на маленьком динамике часов), шумовая ударная
 * (бочка, малый барабан, хэт). Без аудиофайлов в исходниках: PCM 16 бит моно строится кодом; готовые файлы тем
 * для приложения собираются командой `gradlew :core:renderTheme`, тесты следят, чтобы они совпадали с кодом.
 * Результат детерминирован.
 *
 * Две песни ([Songs]): тема меню (ля минор, 30.0 с) и победная фанфара финала (до мажор, 20.0 с, тот же звук, другая роль).
 */
object ChiptuneSynth {
    const val SAMPLE_RATE = 22050
    private const val PEAK = 0.9

    // ---- песня -------------------------------------------------------------------------------------------------

    /** Аккорд такта: бас и четыре тона арпеджио (по возрастанию). */
    class Chord(val name: String, val bass: Int, val arp: IntArray) {
        val pitchClasses: Set<Int> = arp.map { it % 12 }.toSet()
    }

    enum class ArpMode { NONE, PATTERN, HOLD }
    enum class BassMode { NONE, PULSE, HOLD }

    /** Флаги ударных в такте. */
    object Drums {
        const val KICK = 1      // бочка на долях 1 и 3
        const val SNARE = 2     // малый барабан на долях 2 и 4
        const val HAT = 4       // хэт на каждой «и»
        const val FILL = 8      // дробь малого барабана шестнадцатыми на последней доле
        const val KICK1 = 16    // одна бочка на первой доле
    }

    /** Песня: темп, число тактов, аккорды и мелодия по тактам, режимы каналов по тактам. */
    class Song(
        val name: String, val bpm: Double, val bars: Int,
        val chords: List<Chord>,
        /** Мелодия по тактам: (нота MIDI, длительность в восьмых), 0 = пауза; сумма в такте — 8. */
        val lead: List<List<Pair<Int, Int>>>,
        val arp: (Int) -> ArpMode, val bass: (Int) -> BassMode, val drums: (Int) -> Int,
        val fadeOutS: Double = 1.2,
    ) {
        init { require(chords.size == bars && lead.size == bars) { "$name: аккордов ${chords.size}, мелодия ${lead.size}, тактов $bars" } }
        val durationS: Double get() = bars * 4 * 60.0 / bpm
    }

    // ---- ноты (MIDI): A4 = 69 ----------------------------------------------------------------------------------

    private val AM = Chord("Am", 45, intArrayOf(57, 60, 64, 69))
    private val F = Chord("F", 41, intArrayOf(53, 57, 60, 65))
    private val C = Chord("C", 48, intArrayOf(55, 60, 64, 67))
    private val G = Chord("G", 43, intArrayOf(55, 59, 62, 67))
    private val DM = Chord("Dm", 50, intArrayOf(57, 62, 65, 69))
    private val E = Chord("E", 40, intArrayOf(52, 56, 59, 64))

    private val THEME_A = listOf(
        listOf(76 to 2, 72 to 1, 76 to 1, 81 to 2, 76 to 1, 72 to 1),  // Am
        listOf(77 to 2, 72 to 1, 77 to 1, 81 to 2, 77 to 1, 72 to 1),  // F
        listOf(79 to 2, 76 to 1, 79 to 1, 84 to 2, 79 to 1, 76 to 1),  // C
        listOf(79 to 2, 74 to 1, 79 to 1, 83 to 2, 79 to 1, 74 to 1),  // G
    )
    private val THEME_B = listOf(
        listOf(77 to 3, 76 to 1, 74 to 2, 69 to 2),                    // Dm
        listOf(72 to 3, 71 to 1, 69 to 2, 64 to 2),                    // Am
        listOf(71 to 2, 68 to 2, 71 to 2, 76 to 2),                    // E
        listOf(81 to 4, 0 to 2, 76 to 2),                              // Am
    )

    /**
     * Тема меню: такты 1–4 вступление (арпеджио, бас, ударные, к концу — «зов» мелодии), 5–8 тема A (Am F C G),
     * 9–12 тема B (Dm Am E Am), 13–16 тема A с каденцией и затуханием на аккорде Am.
     */
    private val MENU = Song(
        name = "menu", bpm = 128.0, bars = 16,
        chords = listOf(AM, F, C, G, AM, F, C, G, DM, AM, E, AM, AM, F, G, AM),
        lead = List(16) { bar ->
            when (bar) {
                2 -> listOf(76 to 2, 72 to 2, 67 to 4)
                3 -> listOf(71 to 2, 74 to 2, 79 to 4)
                in 4..7 -> THEME_A[bar - 4]
                in 8..11 -> THEME_B[bar - 8]
                12 -> THEME_A[0]
                13 -> THEME_A[1]
                14 -> THEME_A[3]
                15 -> listOf(81 to 8)
                else -> emptyList()
            }
        },
        arp = { bar -> if (bar < 15) ArpMode.PATTERN else ArpMode.HOLD },
        bass = { bar -> when (bar) { 0 -> BassMode.NONE; 15 -> BassMode.HOLD; else -> BassMode.PULSE } },
        drums = { bar ->
            when (bar) {
                0 -> 0
                1 -> Drums.KICK or Drums.HAT
                15 -> Drums.KICK1
                3, 11 -> Drums.KICK or Drums.SNARE or Drums.HAT or Drums.FILL
                else -> Drums.KICK or Drums.SNARE or Drums.HAT
            }
        },
        fadeOutS = 1.2,
    )

    /**
     * Победная фанфара финала (до мажор, 144 уд/мин, 12 тактов = 20.0 с — ровно длина мультика): такты 1–2 — «горн»
     * (восходящее арпеджио и держимая верхняя до), 3–6 — главная тема (F G C Am), 7–8 — подъём (F G), 9–10 — тема
     * октавой выше (C F), 11–12 — каденция G → C и затухание на мажорном аккорде.
     */
    private val VICTORY = Song(
        name = "victory", bpm = 144.0, bars = 12,
        chords = listOf(C, C, F, G, C, AM, F, G, C, F, G, C),
        lead = listOf(
            listOf(67 to 1, 72 to 1, 76 to 1, 79 to 3, 76 to 1, 79 to 1),      // C   горн: соль до ми СОЛЬ…
            listOf(84 to 3, 79 to 1, 84 to 4),                                  // C   верхняя до
            listOf(81 to 2, 77 to 1, 81 to 1, 84 to 2, 81 to 1, 77 to 1),      // F
            listOf(86 to 2, 83 to 1, 79 to 1, 86 to 2, 83 to 1, 79 to 1),      // G
            listOf(84 to 2, 79 to 1, 76 to 1, 79 to 2, 76 to 1, 72 to 1),      // C
            listOf(81 to 2, 76 to 1, 72 to 1, 76 to 2, 72 to 1, 69 to 1),      // Am
            listOf(77 to 3, 81 to 1, 84 to 2, 81 to 2),                         // F   подъём
            listOf(83 to 3, 86 to 1, 88 to 4),                                  // G
            listOf(84 to 2, 88 to 2, 84 to 2, 79 to 2),                         // C   тема выше
            listOf(84 to 2, 81 to 2, 77 to 4),                                  // F
            listOf(86 to 2, 83 to 2, 79 to 2, 83 to 2),                         // G   каденция
            listOf(84 to 8),                                                    // C   финал
        ),
        arp = { bar -> if (bar < 11) ArpMode.PATTERN else ArpMode.HOLD },
        bass = { bar -> when (bar) { 0, 11 -> BassMode.HOLD; else -> BassMode.PULSE } },
        drums = { bar ->
            when (bar) {
                0 -> 0
                1 -> Drums.KICK or Drums.SNARE
                7, 10 -> Drums.KICK or Drums.SNARE or Drums.HAT or Drums.FILL
                11 -> Drums.KICK1
                else -> Drums.KICK or Drums.SNARE or Drums.HAT
            }
        },
        fadeOutS = 1.0,
    )

    object Songs { val MENU = ChiptuneSynth.MENU; val VICTORY = ChiptuneSynth.VICTORY }

    // совместимость: прежний API относился к теме меню
    const val BPM = 128.0
    const val BARS = 16
    const val DURATION_S = BARS * 4 * 60.0 / BPM            // 30.0
    val chords: List<Chord> get() = MENU.chords
    val lead: List<List<Pair<Int, Int>>> get() = MENU.lead

    fun totalSamples(song: Song, sampleRate: Int = SAMPLE_RATE): Int = (song.durationS * sampleRate).roundToInt()
    fun totalSamples(sampleRate: Int = SAMPLE_RATE): Int = totalSamples(MENU, sampleRate)

    private val ARP_PATTERN = intArrayOf(0, 1, 2, 3, 2, 1, 0, 1, 2, 3, 2, 1, 0, 1, 2, 1)

    fun midiToHz(n: Int): Double = 440.0 * 2.0.pow((n - 69) / 12.0)

    // ---- огибающие и генераторы ---------------------------------------------------------------------------------

    private class Env(val attack: Double, val decay: Double, val sustain: Double, val release: Double) {
        fun level(t: Double, len: Double): Double {
            fun body(x: Double) = when {
                x < attack -> x / attack
                x < attack + decay -> 1.0 - (1.0 - sustain) * ((x - attack) / decay)
                else -> sustain
            }
            return if (t <= len) body(t) else body(len) * (1.0 - (t - len) / release).coerceAtLeast(0.0)
        }
    }

    private val LEAD_ENV = Env(0.004, 0.12, 0.65, 0.04)
    private val ARP_ENV = Env(0.002, 0.07, 0.25, 0.01)
    private val BASS_ENV = Env(0.003, 0.10, 0.75, 0.03)

    /** 15-битный регистр сдвига как у шумового канала NES. */
    private class Lfsr {
        private var reg = 1
        private var acc = 0.0
        fun next(rate: Double, sr: Int): Double {
            acc += rate / sr
            while (acc >= 1.0) {
                val bit = (reg xor (reg shr 1)) and 1
                reg = (reg shr 1) or (bit shl 14)
                acc -= 1.0
            }
            return if (reg and 1 == 0) 1.0 else -1.0
        }
    }

    private enum class Wave { PULSE, TRIANGLE }

    private fun wave(w: Wave, phase: Double, duty: Double): Double = when (w) {
        // импульс с нулевым средним: иначе несимметричная скважность даёт постоянное смещение (щелчки, потеря запаса громкости)
        Wave.PULSE -> (if (phase < duty) 1.0 - duty else -duty) * 2.0
        Wave.TRIANGLE -> 4.0 * abs(phase - 0.5) - 1.0
    }

    /** Одна нота тонального канала; сэмплы добавляются в [buf]. [vibrato] — лёгкое вибрато на длинных нотах. */
    fun addTone(buf: FloatArray, sr: Int, startS: Double, lenS: Double, hz: Double, kind: Int, duty: Double,
                gain: Double, attack: Double, decay: Double, sustain: Double, release: Double, vibrato: Boolean = false) {
        val env = Env(attack, decay, sustain, release)
        val w = if (kind == 0) Wave.PULSE else Wave.TRIANGLE
        val i0 = (startS * sr).roundToInt()
        val i1 = minOf(buf.size, ((startS + lenS + release) * sr).roundToInt())
        var phase = 0.0
        for (i in i0 until i1) {
            val t = (i - i0).toDouble() / sr
            var f = hz
            if (vibrato && t > 0.15) f *= 2.0.pow(0.25 / 12.0 * sin(2 * PI * 5.5 * t))
            phase += f / sr
            phase -= kotlin.math.floor(phase)
            buf[i] += (wave(w, phase, duty) * env.level(t, lenS) * gain).toFloat()
        }
    }

    private fun addKick(buf: FloatArray, sr: Int, startS: Double, gain: Double) {
        val i0 = (startS * sr).roundToInt()
        val i1 = minOf(buf.size, i0 + (0.16 * sr).toInt())
        var phase = 0.0
        for (i in i0 until i1) {
            val t = (i - i0).toDouble() / sr
            phase += (45.0 + 120.0 * exp(-t / 0.03)) / sr
            phase -= kotlin.math.floor(phase)
            buf[i] += (wave(Wave.TRIANGLE, phase, 0.5) * exp(-t / 0.05) * gain).toFloat()
        }
    }

    private fun addNoise(buf: FloatArray, sr: Int, startS: Double, lenS: Double, rate: Double, tau: Double, gain: Double, toneHz: Double = 0.0) {
        val lfsr = Lfsr()
        val i0 = (startS * sr).roundToInt()
        val i1 = minOf(buf.size, i0 + (lenS * sr).toInt())
        var phase = 0.0
        for (i in i0 until i1) {
            val t = (i - i0).toDouble() / sr
            var v = lfsr.next(rate, sr) * exp(-t / tau)
            if (toneHz > 0) {
                phase += toneHz / sr; phase -= kotlin.math.floor(phase)
                v += 0.5 * wave(Wave.TRIANGLE, phase, 0.5) * exp(-t / 0.03)
            }
            buf[i] += (v * gain).toFloat()
        }
    }

    // ---- сведение -----------------------------------------------------------------------------------------------

    /** Строит тему меню (прежний вызов). */
    fun render(sampleRate: Int = SAMPLE_RATE): ShortArray = render(MENU, sampleRate)

    /**
     * Строит песню. Длина — ровно [totalSamples]; пик нормирован на 0.9 полной шкалы; последние [Song.fadeOutS] с — затухание.
     * Порядок вызовов внутри такта (арпеджио → бас → ударные → мелодия) фиксирован: он определяет порядок сложения
     * вещественных чисел, а значит и побайтовую воспроизводимость готовых файлов.
     */
    fun render(song: Song, sampleRate: Int = SAMPLE_RATE): ShortArray {
        val sr = sampleRate
        val n = totalSamples(song, sr)
        val buf = FloatArray(n)
        val eighth = 60.0 / song.bpm / 2
        val sixteenth = eighth / 2
        val barS = eighth * 8

        for (bar in 0 until song.bars) {
            val t0 = bar * barS
            val chord = song.chords[bar]

            // арпеджио
            when (song.arp(bar)) {
                ArpMode.PATTERN -> for (k in 0 until 16) {
                    addTone(buf, sr, t0 + k * sixteenth, sixteenth * 0.9, midiToHz(chord.arp[ARP_PATTERN[k]]), 0, 0.25,
                        0.14, ARP_ENV.attack, ARP_ENV.decay, ARP_ENV.sustain, ARP_ENV.release)
                }
                ArpMode.HOLD -> for (tone in chord.arp) {
                    addTone(buf, sr, t0, barS, midiToHz(tone), 0, 0.25, 0.08, 0.004, 0.3, 0.6, 0.2)
                }
                ArpMode.NONE -> {}
            }

            // бас: треугольник + тихая квадратная октава
            when (song.bass(bar)) {
                BassMode.PULSE -> for (slot in 0 until 8) {
                    val note = chord.bass + if (slot == 2 || slot == 6) 12 else 0
                    val s = t0 + slot * eighth
                    addTone(buf, sr, s, eighth * 0.85, midiToHz(note), 1, 0.5, 0.30, BASS_ENV.attack, BASS_ENV.decay, BASS_ENV.sustain, BASS_ENV.release)
                    addTone(buf, sr, s, eighth * 0.85, midiToHz(note + 12), 0, 0.5, 0.06, BASS_ENV.attack, 0.08, 0.5, BASS_ENV.release)
                }
                BassMode.HOLD -> addTone(buf, sr, t0, barS, midiToHz(chord.bass), 1, 0.5, 0.30, 0.003, 0.3, 0.7, 0.3)
                BassMode.NONE -> {}
            }

            // ударные
            val d = song.drums(bar)
            if (d and (Drums.KICK or Drums.SNARE or Drums.HAT) != 0) {
                for (slot in 0 until 8) {
                    val s = t0 + slot * eighth
                    if (d and Drums.KICK != 0 && slot % 4 == 0) addKick(buf, sr, s, 0.45)
                    if (d and Drums.SNARE != 0 && slot % 4 == 2) addNoise(buf, sr, s, 0.16, 9000.0, 0.05, 0.28, 190.0)
                    if (d and Drums.HAT != 0 && slot % 2 == 1) addNoise(buf, sr, s, 0.05, 16000.0, 0.012, 0.10)
                }
            }
            if (d and Drums.FILL != 0) for (k in 0 until 4)                      // «заполнение» перед сменой темы
                addNoise(buf, sr, t0 + 6 * eighth + k * sixteenth, 0.12, 9000.0, 0.05, 0.22, 190.0)
            if (d and Drums.KICK1 != 0) addKick(buf, sr, t0, 0.45)

            // мелодия
            var pos = 0
            for ((note, len) in song.lead[bar]) {
                if (note != 0) addTone(buf, sr, t0 + pos * eighth, len * eighth * 0.95, midiToHz(note), 0, 0.5,
                    0.30, LEAD_ENV.attack, LEAD_ENV.decay, LEAD_ENV.sustain, LEAD_ENV.release, vibrato = len >= 4)
                pos += len
            }
        }

        // нормировка по пику и затухание хвоста
        var peak = 0f
        for (v in buf) if (abs(v) > peak) peak = abs(v)
        val k = if (peak > 0f) (PEAK / peak).toFloat() else 1f
        val fadeStart = n - (song.fadeOutS * sr).toInt()
        return ShortArray(n) { i ->
            var v = buf[i] * k
            if (i >= fadeStart) v *= ((n - i).toFloat() / (n - fadeStart)).coerceIn(0f, 1f)
            (v * 32767f).roundToInt().coerceIn(-32767, 32767).toShort()
        }
    }

    /** Простая упаковка PCM 16 бит моно в WAV (для прослушивания на ПК). */
    fun toWav(pcm: ShortArray, sampleRate: Int = SAMPLE_RATE): ByteArray {
        val dataLen = pcm.size * 2
        val out = java.io.ByteArrayOutputStream(44 + dataLen)
        fun i32(v: Int) { out.write(v and 0xFF); out.write((v shr 8) and 0xFF); out.write((v shr 16) and 0xFF); out.write((v shr 24) and 0xFF) }
        fun i16(v: Int) { out.write(v and 0xFF); out.write((v shr 8) and 0xFF) }
        out.write("RIFF".toByteArray()); i32(36 + dataLen); out.write("WAVE".toByteArray())
        out.write("fmt ".toByteArray()); i32(16); i16(1); i16(1); i32(sampleRate); i32(sampleRate * 2); i16(2); i16(16)
        out.write("data".toByteArray()); i32(dataLen)
        for (s in pcm) i16(s.toInt())
        return out.toByteArray()
    }
}
