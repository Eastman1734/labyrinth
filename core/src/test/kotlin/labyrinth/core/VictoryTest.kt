package labyrinth.core

import kotlin.math.*
import kotlin.test.*

class VictorySongTest {
    private val song = ChiptuneSynth.Songs.VICTORY
    private val sr = ChiptuneSynth.SAMPLE_RATE
    private val pcm: ShortArray by lazy { ChiptuneSynth.render(song) }

    private fun rms(a: ShortArray, from: Int, to: Int): Double { var s = 0.0; for (i in from until to) s += a[i].toDouble() * a[i]; return sqrt(s / (to - from)) / 32767.0 }
    private fun bar(b: Int) = Pair((b * 60.0 * 4 / song.bpm * sr).toInt(), ((b + 1) * 60.0 * 4 / song.bpm * sr).toInt())

    @Test fun exactlyTwentySecondsToMatchTheCutscene() {
        assertEquals(20.0, song.durationS, 1e-12); assertEquals(20 * sr, pcm.size); assertEquals(12, song.bars)
    }

    @Test fun deterministic() { assertTrue(pcm.contentEquals(ChiptuneSynth.render(song))) }

    @Test fun levelsAreSane_noClipping_noDc_fadesOut() {
        val peak = pcm.maxOf { abs(it.toInt()) } / 32767.0
        assertTrue(peak in 0.85..0.91, "пик $peak")
        assertTrue(abs(pcm.sumOf { it.toDouble() } / pcm.size / 32767.0) < 0.003, "постоянная составляющая")
        val total = rms(pcm, 0, pcm.size)
        assertTrue(total in 0.04..0.35, "RMS $total")
        assertTrue(rms(pcm, pcm.size - (0.1 * sr).toInt(), pcm.size) < 0.15 * total, "должно затухать в конце")
    }

    @Test fun fanfareOpensAtFullLoudnessAndDrumsAddPunch() {
        // Фанфара — не нарастание, как меню: уже первый такт (горн + арпеджио + бас) на полной громкости, поэтому RMS ровный;
        // а ударные видны по ПИКАМ: такт 1 без ударных заметно «мягче» такта 2 с бочкой и малым барабаном.
        fun peak(b: Int): Double { val (a, e) = bar(b); var m = 0.0; for (i in a until e) m = max(m, abs(pcm[i] / 32767.0)); return m }
        val r = (0 until 12).map { val (a, b) = bar(it); rms(pcm, a, b) }
        for ((i, v) in r.withIndex()) assertTrue(v > 0.01, "такт ${i + 1} тихий: $v")
        val body = r.subList(0, 11); assertTrue(body.max() < 1.25 * body.min(), "громкость тактов 1–11 должна быть ровной: $body")
        assertTrue(peak(1) > 1.3 * peak(0), "ударные должны добавлять пик: такт 2 ${peak(1)} против такта 1 ${peak(0)}")
        assertTrue(r[11] < r[10], "финальный такт затухает")
    }

    @Test fun melodyIsInCMajorAndOnChordTonesOnStrongBeats() {
        val scale = setOf(0, 2, 4, 5, 7, 9, 11)
        for (b in 0 until 12) {
            val notes = song.lead[b]
            assertEquals(8, notes.sumOf { it.second }, "такт ${b + 1}: длительности")
            val first = notes.first().first
            assertTrue(first != 0 && first % 12 in song.chords[b].pitchClasses, "такт ${b + 1}: первая нота ($first) не из аккорда ${song.chords[b].name}")
            for ((n, _) in notes) if (n != 0) { assertTrue(n % 12 in scale, "такт ${b + 1}: нота $n вне до мажора"); assertTrue(n in 60..90, "диапазон $n") }
        }
    }

    @Test fun harmonyIsAMajorKeyCadence() {
        assertEquals(listOf("C", "C", "F", "G", "C", "Am", "F", "G", "C", "F", "G", "C"), song.chords.map { it.name })
        assertEquals(84, song.lead.last().single().first)                       // финал — верхняя «до» на аккорде C
        assertTrue(song.chords.first().pitchClasses == setOf(0, 4, 7) && song.chords.last().pitchClasses == setOf(0, 4, 7))
    }

    @Test fun victoryIsMajorWhileMenuIsMinor() {
        // победа звучит «светло»: основная тональность — мажорный аккорд (С: до-ми-соль), а у меню — минорный (Am: ля-до-ми)
        val major = ChiptuneSynth.Songs.VICTORY.chords.last().pitchClasses
        val minor = ChiptuneSynth.Songs.MENU.chords.last().pitchClasses
        assertTrue(4 in major && 3 !in major, "мажорная терция"); assertTrue(0 in minor && 3 !in minor && 4 in minor)
        assertTrue(ChiptuneSynth.Songs.VICTORY.bpm > ChiptuneSynth.Songs.MENU.bpm, "победа бодрее меню")
    }
}
