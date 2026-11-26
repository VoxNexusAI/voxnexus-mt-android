package ai.voxnexus.mt.demo.ui

import ai.voxnexus.mt.demo.engine.Translation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class LanguagePairTest {
    private val pair = LanguagePair("zh-Hans", "en")

    @Test
    fun picksASide() {
        assertEquals(LanguagePair("ja", "en"), pair.pick(LanguagePair.Side.SOURCE, "ja"))
        assertEquals(LanguagePair("zh-Hans", "ja"), pair.pick(LanguagePair.Side.TARGET, "ja"))
    }

    @Test
    fun pickingTheOtherSidesLanguageSwaps() {
        assertEquals(LanguagePair("en", "zh-Hans"), pair.pick(LanguagePair.Side.SOURCE, "en"))
        assertEquals(LanguagePair("en", "zh-Hans"), pair.pick(LanguagePair.Side.TARGET, "zh-Hans"))
    }

    @Test
    fun fallsBackToASupportedPair() {
        assertEquals(pair, pair.supportedBy(listOf("en", "zh-Hans", "ja")))
        assertEquals(LanguagePair.DEFAULT, LanguagePair("xx", "en").supportedBy(listOf("en", "zh-Hans")))
        assertEquals(LanguagePair("de", "fr"), LanguagePair("xx", "yy").supportedBy(listOf("de", "fr")))
        assertEquals(LanguagePair("xx", "yy"), LanguagePair("xx", "yy").supportedBy(emptyList()))
    }
}

class TestCasesTest {
    @Test
    fun parsesCases() {
        val cases = TestCases.parse(
            listOf(
                "# id\tsource\ttarget\ttext",
                "",
                "a\ten\tzh-Hans\tHello",
                "b\ten\tja\tOne\\nTwo\t300",
                "broken\ten",
            )
        )
        assertEquals(2, cases.size)
        assertEquals(TestCase("a", "en", "zh-Hans", "Hello"), cases[0])
        assertEquals("One\nTwo", cases[1].text)
        assertEquals(300L, cases[1].cancelAfterMs)
        assertNull(cases[0].cancelAfterMs)
    }
}

class StatsTest {
    private val strings = StatsStrings("Stopped", "Limit", "encode %d ms", "first %d ms", "%s tok/s", "%s s", " | ")
    private val r = Translation("x", false, false, 10, 20, 26.4, 32.9, 100.0, 123.0)

    @Test
    fun formatsTheStatsLine() {
        assertEquals("encode 26 ms | first 32 ms | 200 tok/s | 0.12 s", Stats.format(r, strings))
    }

    @Test
    fun aStoppedTranslationOnlyShowsItsTime() {
        assertEquals("Stopped | 0.12 s", Stats.format(r.copy(cancelled = true), strings))
    }

    @Test
    fun markesTruncation() {
        assertTrue(Stats.format(r.copy(truncated = true), strings).startsWith("Limit | "))
    }
}

class LanguagesTest {
    @Test
    fun shortChineseNamesInEnglishAndChinese() {
        assertEquals("Chinese (Simplified)", Languages.localName("zh-Hans", Locale.ENGLISH))
        assertEquals("\u7e41\u4f53\u4e2d\u6587", Languages.localName("zh-Hant", Locale.SIMPLIFIED_CHINESE))
        assertEquals("\u7b80\u4f53\u4e2d\u6587", Languages.nativeName("zh-Hans"))
        assertEquals("\u7e41\u9ad4\u4e2d\u6587", Languages.nativeName("zh-Hant"))
    }

    @Test
    fun traditionalChineseUi() {
        for (ui in listOf(Locale.TRADITIONAL_CHINESE, Locale.forLanguageTag("zh-HK"), Locale.forLanguageTag("zh-Hant-CN"))) {
            assertTrue(Languages.isTraditional(ui))
            assertEquals("\u7c21\u9ad4\u4e2d\u6587", Languages.localName("zh-Hans", ui))
            assertEquals("\u7e41\u9ad4\u4e2d\u6587", Languages.localName("zh-Hant", ui))
        }
        assertFalse(Languages.isTraditional(Locale.SIMPLIFIED_CHINESE))
        assertFalse(Languages.isTraditional(Locale.forLanguageTag("zh-Hans-TW")))
        assertFalse(Languages.isTraditional(Locale.CHINESE))
    }

    @Test
    fun icuNamesForOtherUiLanguages() {
        assertFalse(Languages.localName("zh-Hans", Locale.FRENCH) == "Chinese (Simplified)")
    }

    @Test
    fun searchMatchesCodesAndNames() {
        assertTrue(Languages.matches("ja", "japan", Locale.ENGLISH))
        assertTrue(Languages.matches("ja", "ja", Locale.ENGLISH))
        assertFalse(Languages.matches("ja", "korean", Locale.ENGLISH))
    }

    @Test
    fun sortsByLocalName() {
        assertEquals(listOf("en", "de", "ja"), Languages.sorted(listOf("ja", "de", "en"), Locale.ENGLISH))  // English, German, Japanese
    }
}
