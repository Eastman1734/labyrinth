package labyrinth.core

import kotlin.math.*
import kotlin.test.*

class CutsceneTest {
    private val n = Cutscene.W * Cutscene.H
    private fun frame(t: Double): IntArray { val a = IntArray(n); Cutscene.render(t, a); return a }
    private fun lum(c: Int) = 0.3 * ((c shr 16) and 0xFF) + 0.59 * ((c shr 8) and 0xFF) + 0.11 * (c and 0xFF)
    private fun meanLum(a: IntArray) = a.sumOf { lum(it) } / a.size
    private val heroOrange = 0xFFFF7A1A.toInt()

    @Test fun durationMatchesTheVictoryMusicExactly() {
        assertEquals(ChiptuneSynth.Songs.VICTORY.durationS, Cutscene.DURATION_S, 1e-9)
        assertEquals(96, Cutscene.W); assertEquals(480, Cutscene.W * 5)      // масштаб ×5 даёт ровно экран часов
    }

    @Test fun everyFrameRendersWithoutErrorsAndIsOpaque() {
        var t = -1.0
        while (t <= 22.0) { val f = frame(t); assertTrue(f.all { (it ushr 24) == 0xFF }, "прозрачный пиксель в кадре t=$t"); t += 0.125 }
    }

    @Test fun deterministic() { for (t in listOf(0.0, 3.3, 9.9, 17.7, 20.0)) assertTrue(frame(t).contentEquals(frame(t)), "t=$t") }

    @Test fun startsFromDarknessAndBrightensIntoDay() {
        assertTrue(meanLum(frame(0.0)) < 5, "в начале экран тёмный (выход из темноты)")
        val dawn = meanLum(frame(1.5)); val noon = meanLum(frame(19.0))
        assertTrue(noon > dawn + 25, "рассвет → день: $dawn → $noon")
    }

    @Test fun heroIsAlwaysOnScreenOnceHeAppears() {
        for (t in listOf(1.0, 2.0, 3.5, 6.0, 10.0, 14.0, 17.0, 17.6, 18.4, 19.8)) {
            val orange = frame(t).count { it == heroOrange }
            assertTrue(orange >= 20, "герой не виден в t=$t (оранжевых пикселей $orange)")
        }
    }

    @Test fun cameraIsMonotonicAndSmooth() {
        var prev = 0.0; var t = 0.0; var maxStep = 0.0
        while (t <= 20.0) { val x = Cutscene.cameraX(t); assertTrue(x >= prev - 1e-9, "камера пошла назад в t=$t"); maxStep = max(maxStep, x - prev); prev = x; t += 1.0 / 60 }
        assertEquals(0.0, Cutscene.cameraX(2.9), 0.0); assertEquals(196.0, Cutscene.cameraX(19.0), 1e-9); assertEquals(16.0, Cutscene.cameraX(5.0), 1e-9)
        assertTrue(maxStep <= 16.0 / 60 + 1e-9, "скорость камеры выше 16 px/с: $maxStep за кадр")
        // непрерывность на стыках участков
        for (b in listOf(3.0, 5.0, 15.5, 17.0)) assertEquals(Cutscene.cameraX(b - 1e-6), Cutscene.cameraX(b + 1e-6), 1e-3, "разрыв в $b")
    }

    @Test fun heroWalksOutOfTheGateThenStaysWhileTheWorldScrolls() {
        assertEquals(22.0, Cutscene.heroScreenX(0.0), 0.0); assertEquals(36.0, Cutscene.heroScreenX(3.0), 1e-9); assertEquals(36.0, Cutscene.heroScreenX(18.0), 0.0)
        var prev = 0.0; var t = 0.0; while (t <= 4.0) { val x = Cutscene.heroScreenX(t); assertTrue(x >= prev); prev = x; t += 0.05 }
    }

    @Test fun framesActuallyChangeOverTime_noFrozenAnimation() {
        var changed = 0
        var t = 1.0; var last = frame(t)
        while (t < 19.0) { t += 0.25; val f = frame(t); if (!f.contentEquals(last)) changed++; last = f }
        assertTrue(changed >= 70, "анимация «замерзает»: изменилось кадров $changed из 72")
    }

    @Test fun confettiAppearsOnlyAtTheEnd() {
        fun colorful(a: IntArray) = a.count { c -> val r = (c shr 16) and 0xFF; val g = (c shr 8) and 0xFF; val b = c and 0xFF; (r == 0xE0 && g == 0x5C && b == 0xFF) || (r == 0x7C && g == 0xFC && b == 0x6A) }
        assertEquals(0, colorful(frame(10.0))); assertTrue(colorful(frame(18.5)) >= 3, "конфетти не видно в финале")
    }
}
