package labyrinth.core

import java.io.File
import kotlin.math.*
import kotlin.test.*

class RoundTextTest {
    private val R = 240.0
    private val margin = MenuLayout.EDGE_MARGIN
    /** Грубая «худшая» метрика: средняя ширина символа 0.62 кегля (шире Roboto, близко к DejaVu Sans). */
    private fun wide(text: String): (Double) -> Double = { s -> text.length * 0.62 * s }

    @Test fun chordMatchesPythagoras() {
        assertEquals(240.0, RoundText.halfChord(240.0, 0.0), 1e-9)
        assertEquals(192.0, RoundText.halfChord(240.0, 144.0), 1e-9)       // 144-192-240
        assertEquals(0.0, RoundText.halfChord(240.0, 240.0), 0.0)
        assertEquals(0.0, RoundText.halfChord(240.0, 999.0), 0.0)
    }

    @Test fun shortTextAtCenterKeepsMaxSize() {
        val f = RoundText.fit(R, 0.0, 40.0, 22.0, margin, 0.0, wide("Играть"))
        assertTrue(f.fits); assertEquals(40.0, f.size, 0.0)
    }

    @Test fun longTextShrinksToFitTheChord_andNeverExceedsIt() {
        for (dy in listOf(-170.0, -100.0, 0.0, 90.0, 150.0, 175.0)) for (text in listOf("Сопротивление качению", "слишком крутой наклон", "Ступень 6 · 10 колец", "Датчик наклона")) {
            val f = RoundText.fit(R, dy, 40.0, 10.0, margin, 0.0, wide(text))
            if (f.fits) {
                val w = wide(text)(f.size)
                assertTrue(w <= RoundText.allowedWidth(R, dy, f.size, margin) + 1e-6, "dy=$dy «$text»: ширина $w больше хорды")
                // и «углы» текстового прямоугольника действительно внутри круга с запасом
                val top = abs(dy - RoundText.ASCENT * f.size); val bottom = abs(dy + RoundText.DESCENT * f.size)
                for (d in listOf(top, bottom)) assertTrue(hypot(w / 2, d) <= R - margin + 1e-6, "угол вне круга: dy=$dy «$text»")
            }
        }
    }

    @Test fun nearerTheEdgeMeansSmallerOrEqualSize() {
        val text = "Сопротивление качению"
        var prev = Double.MAX_VALUE
        for (dy in listOf(0.0, 60.0, 110.0, 150.0, 180.0)) {
            val f = RoundText.fit(R, dy, 40.0, 5.0, margin, 0.0, wide(text))
            assertTrue(f.size <= prev + 1e-9, "dy=$dy"); prev = f.size
        }
    }

    @Test fun textBeyondTheCircleIsReportedAsNotFitting() {
        val f = RoundText.fit(R, 235.0, 40.0, 16.0, margin, 0.0, wide("Выход"))
        assertFalse(f.fits)
    }

    @Test fun extraWidthReservesRoomForIcons() {
        val without = RoundText.fit(R, 100.0, 40.0, 10.0, margin, 0.0, wide("Сбросить прогресс"))
        val withDot = RoundText.fit(R, 100.0, 40.0, 10.0, margin, MenuLayout.DOT_EXTRA, wide("Сбросить прогресс"))
        assertTrue(withDot.size < without.size)
    }

    @Test fun layoutLinesStayInsideTheirRows() {
        for (kind in MenuLayout.Kind.values()) for (sub in listOf(false, true)) {
            val h = MenuLayout.rowHeight(kind, sub)
            for (l in MenuLayout.lines(kind, sub)) {
                val top = l.baselineOffset - RoundText.ASCENT * l.maxSize; val bottom = l.baselineOffset + RoundText.DESCENT * l.maxSize
                assertTrue(top >= -h / 2 - 1 && bottom <= h / 2 + 1, "$kind sub=$sub ${l.role}: текст ($top…$bottom) вылезает из строки высотой $h")
            }
        }
    }

    @Test fun mainAndPauseMenusFitWithoutScrolling() {
        val region = 480 * (MenuLayout.LIST_BOTTOM_FRAC - MenuLayout.LIST_TOP_FRAC)
        val main = MenuLayout.rowHeight(MenuLayout.Kind.ROW, true) * 2 + MenuLayout.rowHeight(MenuLayout.Kind.ROW, false)     // Играть, Уровни (с подписью), Настройки
        assertTrue(main <= region, "главное меню не помещается без прокрутки: $main > $region")
        val pause = MenuLayout.rowHeight(MenuLayout.Kind.ROW, false) * 4 + MenuLayout.rowHeight(MenuLayout.Kind.ROW, true) // пауза: 5 пунктов, один с подписью
        assertTrue(pause > region, "пауза из 5 пунктов прокручивается (это ожидаемо)")
    }

    @Test fun listRegionStartsAndEndsWhereTheCircleIsStillWideEnough() {
        // в самом низу списка круг должен давать хотя бы ~300 px хорды, иначе элементы обрезаются
        val bottomDy = MenuLayout.LIST_BOTTOM_FRAC * 480 - 240
        val topDy = 240 - MenuLayout.LIST_TOP_FRAC * 480
        assertTrue(2 * RoundText.halfChord(R - margin, bottomDy) >= 300.0, "низ списка: узко")
        assertTrue(2 * RoundText.halfChord(R - margin, topDy) >= 300.0, "верх списка: узко")
    }
}

/** Готовые файлы тем лежат в приложении; тесты не дают им разойтись с синтезатором. */
class ThemeAssetTest {
    private fun bundled(name: String): File {
        val candidates = listOf("../app/src/main/res/raw/$name", "app/src/main/res/raw/$name")
        return candidates.map { File(it) }.firstOrNull { it.exists() } ?: fail("нет файла $name: запустите  gradlew :core:renderTheme")
    }

    @Test fun bundledMenuThemeIsExactlyWhatTheSynthesizerRenders() {
        val expected = ChiptuneSynth.toWav(ChiptuneSynth.render())
        assertTrue(bundled("menu_theme.wav").readBytes().contentEquals(expected), "menu_theme.wav устарел: запустите  gradlew :core:renderTheme")
    }

    @Test fun bundledVictoryThemeIsExactlyWhatTheSynthesizerRenders() {
        val expected = ChiptuneSynth.toWav(ChiptuneSynth.render(ChiptuneSynth.Songs.VICTORY))
        assertTrue(bundled("victory_theme.wav").readBytes().contentEquals(expected), "victory_theme.wav устарел: запустите  gradlew :core:renderTheme")
    }

    @Test fun wavHeaderIsTheFixed44BytesTheAppRelyOn() {
        val w = ChiptuneSynth.toWav(ShortArray(10))
        assertEquals(44 + 20, w.size)            // загрузчик в приложении пропускает ровно 44 байта заголовка
    }
}
