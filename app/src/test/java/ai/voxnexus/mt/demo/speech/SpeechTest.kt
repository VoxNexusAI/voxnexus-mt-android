package ai.voxnexus.mt.demo.speech

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A recognizer that "hears" one word per [samplesPerWord] samples of non-silent audio, from [words] in order, and
 * reports an endpoint after [endpointAfter] words of a segment.
 */
private class FakeRecognizer(
    private val words: List<String>,
    private val samplesPerWord: Int = SAMPLE_RATE / 2,
    private val endpointAfter: Int = Int.MAX_VALUE,
) : SpeechRecognizer {
    val calls = mutableListOf<String>()
    private var voiced = 0
    private var next = 0
    private val segment = mutableListOf<String>()
    var tailSamples = 0

    override fun begin() {
        calls += "begin"
        segment.clear()
    }

    override fun accept(samples: FloatArray, count: Int) {
        if ((0 until count).all { samples[it] == 0f }) {
            tailSamples += count
            return
        }
        voiced += count
        while (voiced >= samplesPerWord && next < words.size) {
            voiced -= samplesPerWord
            segment += words[next++]
        }
    }

    override fun text() = segment.joinToString(" ")
    override fun isEndpoint() = segment.size >= endpointAfter

    override fun reset() {
        calls += "reset"
        segment.clear()
    }

    override fun finish() {
        calls += "finish"
    }

    override fun close() {}
}

/** [seconds] of audio at a constant level, delivered in chunks as fast as they are read. */
private class FakeSource(seconds: Double, private val value: Float = 0.1f, private val failOpen: Boolean = false) : AudioSource {
    private var left = (seconds * SAMPLE_RATE).toLong()
    var closed = 0

    override fun open() {
        if (failOpen) throw MicException("in use")
    }

    override fun read(buf: FloatArray): Int {
        if (left <= 0) return -1
        val n = minOf(buf.size.toLong(), left).toInt()
        buf.fill(value, 0, n)
        left -= n
        return n
    }

    override fun close() {
        closed++
    }
}

class SpeechSessionTest {
    private fun chunk(n: Int, value: Float = 0.1f) = FloatArray(n) { value }

    @Test
    fun joinsEnglishSegmentsWithSpacesAndChineseWithout() {
        val en = SpeechSession(FakeRecognizer(listOf("good", "morning", "everyone"), endpointAfter = 2), SpeechLanguages.EN)
        en.feed(chunk(SAMPLE_RATE), SAMPLE_RATE)
        en.feed(chunk(SAMPLE_RATE / 2), SAMPLE_RATE / 2)
        assertEquals("good morning everyone", en.finish())

        val zh = SpeechSession(FakeRecognizer(listOf("\u5927\u5bb6", "\u65e9\u4e0a\u597d"), endpointAfter = 1), SpeechLanguages.ZH)
        zh.feed(chunk(SAMPLE_RATE / 2), SAMPLE_RATE / 2)
        zh.feed(chunk(SAMPLE_RATE / 2), SAMPLE_RATE / 2)
        assertEquals("\u5927\u5bb6\u65e9\u4e0a\u597d", zh.finish())
    }

    @Test
    fun anEndpointStartsANewSegmentAndTheTextKeepsTheOldOnes() {
        val rec = FakeRecognizer(listOf("one", "two", "three"), endpointAfter = 1)
        val s = SpeechSession(rec, SpeechLanguages.EN)
        assertEquals("one", s.feed(chunk(SAMPLE_RATE / 2), SAMPLE_RATE / 2))
        assertEquals("one two", s.feed(chunk(SAMPLE_RATE / 2), SAMPLE_RATE / 2))
        assertEquals(listOf("begin", "reset", "reset"), rec.calls)
    }

    @Test
    fun finishPadsTheEndWithSilence() {
        val rec = FakeRecognizer(listOf("hello"))
        val s = SpeechSession(rec, SpeechLanguages.EN)
        s.feed(chunk(SAMPLE_RATE), SAMPLE_RATE)
        assertEquals("hello", s.finish())
        assertEquals(SpeechSession.TAIL_SAMPLES, rec.tailSamples)
        assertEquals("finish", rec.calls.last())
    }

    @Test
    fun levelFollowsTheLoudness() {
        assertEquals(0f, Level.of(FloatArray(960), 960))
        assertEquals(1f, Level.of(chunk(960, 0.9f), 960))
        val quiet = Level.of(chunk(960, 0.01f), 960)    // -40 dBFS
        assertTrue("$quiet", quiet in 0.4f..0.45f)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class SpeechInputTest {
    private var now = 1_000L

    private fun hold(
        source: AudioSource,
        recognizer: suspend () -> SpeechRecognizer,
        releaseAfterMs: Long?,
    ): Pair<SpeechOutcome, List<SpeechPhase>> {
        var outcome: SpeechOutcome? = null
        val phases = mutableListOf<SpeechPhase>()
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val input = SpeechInput(this, dispatcher, clock = { now })
            input.start(source, SpeechLanguages.EN, recognizer) { outcome = it }
            phases += input.phase.value
            if (releaseAfterMs != null) {
                now += releaseAfterMs
                input.stop()
            }
            advanceUntilIdle()
            phases += input.phase.value
        }
        return outcome!! to phases
    }

    @Test
    fun aHoldIsRecognizedUpToTheRelease() {
        val source = FakeSource(seconds = 10.0)
        val (outcome, phases) = hold(source, { FakeRecognizer(listOf("good", "morning", "and", "more")) }, releaseAfterMs = 1_200)
        // 1.2 s of audio is read (20 chunks of 60 ms), the rest of the source is not
        assertEquals(SpeechOutcome.Text("good morning", audioMs = 1_200, recognizeMs = 0), outcome)
        assertEquals(SpeechPhase.Listening("", 0f), phases.first())
        assertEquals(SpeechPhase.Idle, phases.last())
        assertTrue(source.closed >= 1)
    }

    @Test
    fun aTapIsTooShort() {
        val (outcome, _) = hold(FakeSource(seconds = 10.0), { FakeRecognizer(listOf("x")) }, releaseAfterMs = 300)
        assertEquals(SpeechOutcome.TooShort, outcome)
    }

    @Test
    fun audioWithoutWordsIsNoSpeech() {
        val (outcome, _) = hold(FakeSource(seconds = 10.0), { FakeRecognizer(emptyList()) }, releaseAfterMs = 2_000)
        assertEquals(SpeechOutcome.NoSpeech, outcome)
    }

    @Test
    fun aBusyMicrophoneFails() {
        val (outcome, _) = hold(FakeSource(seconds = 1.0, failOpen = true), { FakeRecognizer(listOf("x")) }, releaseAfterMs = 1_000)
        assertTrue(outcome.toString(), outcome is SpeechOutcome.Failed && outcome.error is MicException)
    }

    @Test
    fun aHoldEndsByItselfAfterAMinute() {
        val (outcome, _) = hold(FakeSource(seconds = 90.0), { FakeRecognizer(listOf("long")) }, releaseAfterMs = null)
        assertTrue(outcome.toString(), outcome is SpeechOutcome.Text && outcome.audioMs == 60_000L)
    }

    @Test
    fun theWordsBeforeTheRecognizerIsLoadedCount() {
        val loaded = CompletableDeferred<SpeechRecognizer>()
        var outcome: SpeechOutcome? = null
        runTest {
            val input = SpeechInput(this, StandardTestDispatcher(testScheduler), clock = { now })
            input.start(FakeSource(seconds = 10.0), SpeechLanguages.EN, { loaded.await() }) { outcome = it }
            advanceUntilIdle()
            // released while the model was still loading: the audio of the whole hold is recognized afterwards
            now += 1_500
            input.stop()
            loaded.complete(FakeRecognizer(listOf("hello", "there", "again")))
            advanceUntilIdle()
        }
        assertEquals("hello there again", (outcome as SpeechOutcome.Text).text)
    }

    @Test
    fun aFileSourceEndsTheHoldAtItsEnd() {
        val (outcome, _) = hold(FakeSource(seconds = 1.0), { FakeRecognizer(listOf("a", "b")) }, releaseAfterMs = null)
        assertEquals(SpeechOutcome.Text("a b", audioMs = 1_000, recognizeMs = 0), outcome)
    }
}
