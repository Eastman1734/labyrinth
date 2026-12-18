package labyrinth.core

import kotlin.test.*

class I18nTest {
    private fun hasCyr(s: String) = s.any { it in '\u0400'..'\u04FF' }
    private fun hasHangul(s: String) = s.any { it in '\uAC00'..'\uD7AF' || it in '\u1100'..'\u11FF' }
    private fun hasKanaOrHan(s: String) = s.any { it in '\u3040'..'\u30FF' || it in '\u4E00'..'\u9FFF' }
    private fun hasHan(s: String) = s.any { it in '\u4E00'..'\u9FFF' }
    private fun placeholders(s: String) = Regex("\\{\\d+}").findAll(s).map { it.value }.sorted().toList()

    @Test fun tenLanguagesInFixedOrder() {
        assertEquals(listOf("en", "ru", "es", "fr", "de", "pt", "it", "zh", "ja", "ko"), Lang.values().map { it.code })
        assertEquals("한국어", Lang.KO.nativeName)
        assertEquals(Lang.KO, Lang.fromCode("ko")); assertEquals(Lang.ZH, Lang.fromCode("zh-CN")); assertEquals(Lang.RU, Lang.fromCode("RU")); assertEquals(Lang.EN, Lang.fromCode("xx")); assertEquals(Lang.EN, Lang.fromCode(null))
    }

    @Test fun everyKeyHasAllTranslationsAndNothingIsBlank() {
        for (k in S.values()) {
            val row = Strings.TABLE[k] ?: fail("нет строки для $k")
            assertEquals(Lang.values().size, row.size, "$k")
            for ((i, v) in row.withIndex()) {
                assertTrue(v.isNotBlank(), "$k/${Lang.values()[i]} пусто")
                assertEquals(v.trim(), v, "$k/${Lang.values()[i]}: пробелы по краям «$v»")
                assertFalse(v.contains("%s") || v.contains("%d"), "$k/${Lang.values()[i]}: Java-формат вместо {n}")
            }
        }
        assertEquals(S.values().size, Strings.TABLE.size)
    }

    @Test fun placeholdersMatchInAllLanguages() {
        for (k in S.values()) {
            val base = placeholders(Strings.TABLE.getValue(k)[0])
            for ((i, v) in Strings.TABLE.getValue(k).withIndex()) assertEquals(base, placeholders(v), "$k/${Lang.values()[i]}: плейсхолдеры расходятся с английским")
        }
    }

    @Test fun columnsAreNotShuffled_scriptsMatchLanguages() {
        for (k in S.values()) {
            if (k == S.V_100HZ || k == S.ABOUT_VERSION && false) continue
            val row = Strings.TABLE.getValue(k)
            assertTrue(hasCyr(row[Lang.RU.ordinal]), "$k: русский без кириллицы «${row[1]}»")
            assertTrue(hasHangul(row[Lang.KO.ordinal]), "$k: корейский без хангыля «${row[9]}»")
            assertTrue(hasKanaOrHan(row[Lang.JA.ordinal]), "$k: японский без кана/иероглифов «${row[8]}»")
            assertTrue(hasHan(row[Lang.ZH.ordinal]), "$k: китайский без иероглифов «${row[7]}»")
            for (l in listOf(Lang.EN, Lang.ES, Lang.FR, Lang.DE, Lang.PT, Lang.IT)) assertFalse(hasCyr(row[l.ordinal]) || hasHangul(row[l.ordinal]) || hasKanaOrHan(row[l.ordinal]), "$k/$l: чужая письменность «${row[l.ordinal]}»")
        }
    }

    @Test fun stringsAreShortEnoughForARoundScreen() {
        for (k in S.values()) for ((i, v) in Strings.TABLE.getValue(k).withIndex()) assertTrue(v.length <= 36, "$k/${Lang.values()[i]}: ${v.length} знаков «$v»")
    }

    @Test fun substitutionAndTimeFormat() {
        val ru = I18n(Lang.RU)
        assertEquals("пройдено 7 из 30", ru.t(S.LEVELS_DONE, 7, 30))
        assertEquals("Tier 3 · 7 rings", I18n(Lang.EN).t(S.TIER, 3, 7))
        assertEquals("12.3 с", ru.time(12_345)); assertEquals("12.3 s", I18n(Lang.EN).time(12_345))
        assertEquals("12.3秒", I18n(Lang.JA).time(12_345)); assertEquals("12.3초", I18n(Lang.KO).time(12_345)); assertEquals("12.3秒", I18n(Lang.ZH).time(12_345))
        for (l in Lang.values()) assertEquals("1:15.0", I18n(l).time(75_000))
        assertEquals("Alex Balin & Claude", Strings.AUTHORS)
    }

    @Test fun licenseAndAuthorsAreInEveryLanguage() {
        for (l in Lang.values()) { val i = I18n(l); assertTrue(i.t(S.ABOUT_LICENSE_VALUE).contains("1"), "$l"); assertTrue(i.t(S.ABOUT_AUTHORS).isNotBlank()) }
    }
}
