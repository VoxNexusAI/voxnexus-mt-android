package ai.voxnexus.mt.demo.engine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A backend that "translates" by upper-casing and streams the result one character at a time. */
private class FakeBackend(
    private val maxChars: Int = Int.MAX_VALUE,
    private val failOn: String? = null,
) : TranslationBackend {
    val calls = mutableListOf<String>()
    var onCall: (String) -> Unit = {}
    override val languages = listOf("en", "zh-Hans", "ja")

    override fun translate(text: String, source: String, target: String, listener: PartialListener?): NativeResult {
        calls += text
        onCall(text)
        if (text == failOn) throw VoxNexusMtException(Status.INFERENCE, "boom")
        if (text.length > maxChars) throw VoxNexusMtException(Status.INPUT_TOO_LONG, "too long")
        val out = text.uppercase()
        for (i in 1..out.length) {
            if (listener?.onPartial(out.substring(0, i)) == false) {
                return NativeResult(out.substring(0, i), text.length, i, false, true, 1.0, 2.0, 3.0, 4.0)
            }
        }
        return NativeResult(out, text.length, out.length, false, false, 1.0, 2.0, 10.0, 12.0)
    }

    override fun cancel() {}
    override fun close() {}
}

class TranslatorTest {
    private fun translator(backend: TranslationBackend, maxChars: Int = 200) =
        Translator(backend, Dispatchers.Unconfined, clock = { 0L }, maxChars = maxChars)

    @Test
    fun keepsLineBreaksAndBlankLines() = runTest {
        val backend = FakeBackend()
        val r = translator(backend).translate("ab\r\n\ncd\n", "en", "ja")
        assertEquals("AB\n\nCD\n", r.text)
        assertEquals(listOf("ab", "cd"), backend.calls)
        assertFalse(r.cancelled)
        assertNull(r.failure)
    }

    @Test
    fun partialsCarryThePreviousLines() = runTest {
        val partials = mutableListOf<String>()
        translator(FakeBackend()).translate("ab\ncd", "en", "ja") { partials += it }
        assertTrue(partials.contains("AB\nC"))
        assertEquals("AB\nCD", partials.last())
    }

    @Test
    fun sumsTheStatsOfAllLines() = runTest {
        val r = translator(FakeBackend()).translate("ab\ncde", "en", "ja")
        assertEquals(5, r.inputTokens)
        assertEquals(5, r.outputTokens)
        assertEquals(2.0, r.encodeMs, 0.0)
        assertEquals(20.0, r.decodeMs, 0.0)
        assertEquals(2.0, r.firstTokenMs, 0.0)
        assertEquals(250.0, r.tokensPerSecond, 1e-9)
    }

    @Test
    fun splitsALineThatIsTooLongIntoSentences() = runTest {
        val backend = FakeBackend(maxChars = 12)
        val r = translator(backend).translate("One two. Three four.", "en", "en")
        assertEquals("ONE TWO. THREE FOUR.", r.text)
        assertEquals(listOf("One two. Three four.", "One two.", "Three four."), backend.calls)
    }

    @Test
    fun joinsSentencesWithoutSpacesForChinese() = runTest {
        val r = translator(FakeBackend(maxChars = 12)).translate("One two. Three four.", "en", "zh-Hans")
        assertEquals("ONE TWO.THREE FOUR.", r.text)
    }

    @Test
    fun cutsASentenceThatIsStillTooLong() = runTest {
        val backend = FakeBackend(maxChars = 10)
        val r = translator(backend, maxChars = 10).translate("aaaa bbbb cccc dddd", "en", "en")
        assertEquals("AAAA BBBB CCCC DDDD", r.text)
        assertEquals(listOf("aaaa bbbb cccc dddd", "aaaa bbbb", "cccc dddd"), backend.calls)
    }

    @Test
    fun keepsWhatWasTranslatedBeforeAFailure() = runTest {
        val r = translator(FakeBackend(failOn = "cd")).translate("ab\ncd\nef", "en", "ja")
        assertEquals("AB\n", r.text)
        assertNotNull(r.failure)
        assertEquals(Status.INFERENCE, r.failure!!.status)
    }

    @Test
    fun cancelStopsTheCurrentLineAndSkipsTheRest() = runTest {
        val backend = FakeBackend()
        val tr = translator(backend)
        backend.onCall = { if (it == "abc") tr.cancel() }
        val r = tr.translate("abc\ndef", "en", "ja")
        assertTrue(r.cancelled)
        assertEquals(listOf("abc"), backend.calls)
        assertEquals("A", r.text)
    }
}
