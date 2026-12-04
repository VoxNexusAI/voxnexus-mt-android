package ai.voxnexus.mt.demo.speech

import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.Executors

/** What the speak button and the input card show. */
sealed interface SpeechPhase {
    data object Idle : SpeechPhase

    /** The finger is down: [text] is what the recognizer has so far, [level] the input level (0..1). */
    data class Listening(val text: String, val level: Float) : SpeechPhase

    /** The finger is up: the recognizer decodes the end of the utterance; [text] is what it had at the release. */
    data class Recognizing(val text: String) : SpeechPhase
}

/** How a hold ended. */
sealed interface SpeechOutcome {
    data class Text(val text: String, val audioMs: Long, val recognizeMs: Long) : SpeechOutcome

    /** Released before [SpeechInput.MIN_SAMPLES]: a tap, not speech. */
    data object TooShort : SpeechOutcome

    /** Audio but no words. */
    data object NoSpeech : SpeechOutcome

    data class Failed(val error: Throwable) : SpeechOutcome
}

/**
 * Press and hold to speak, release to translate. One hold at a time: [start] opens the audio source at once (so the
 * first words are not lost while the recognizer loads), [stop] ends the hold, and the outcome goes to the callback
 * of [start]. The audio is read and decoded on [dispatcher], the single speech thread.
 */
class SpeechInput(
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher = ASR,
    private val clock: () -> Long = SystemClock::elapsedRealtime,
) {
    private val _phase = MutableStateFlow<SpeechPhase>(SpeechPhase.Idle)
    val phase: StateFlow<SpeechPhase> = _phase.asStateFlow()

    private var job: Job? = null

    /** When the hold started and when it ended (0 while held), by [clock]. */
    @Volatile private var openedAt = 0L
    @Volatile private var stoppedAt = 0L

    val active: Boolean get() = job?.isActive == true

    /**
     * Starts a hold in [language] ("zh" or "en"). [recognizer] may load the model; it runs on the speech thread.
     * [onDone] is called on the speech thread once the hold has ended and the phase is back to idle.
     */
    fun start(
        source: AudioSource,
        language: String,
        recognizer: suspend () -> SpeechRecognizer,
        onDone: (SpeechOutcome) -> Unit,
    ) {
        if (active) return
        // the press: audio from here to the release counts, even if the source takes a moment to open
        openedAt = clock()
        stoppedAt = 0
        _phase.value = SpeechPhase.Listening("", 0f)
        job = scope.launch(dispatcher) {
            val outcome = try {
                listen(source, language, recognizer)
            } catch (e: CancellationException) {
                _phase.value = SpeechPhase.Idle
                throw e
            } catch (e: Throwable) {
                SpeechOutcome.Failed(e)
            } finally {
                source.close()
            }
            _phase.value = SpeechPhase.Idle
            onDone(outcome)
        }
    }

    /** The finger is up, or the hold was interrupted: recognize what was said up to now. */
    fun stop() {
        if (stoppedAt == 0L) stoppedAt = clock().coerceAtLeast(1)
    }

    /** Drops the hold without an outcome (the screen goes away). */
    fun cancel() {
        job?.cancel()
    }

    private suspend fun listen(source: AudioSource, language: String, recognizer: suspend () -> SpeechRecognizer): SpeechOutcome {
        source.open()
        val session = SpeechSession(recognizer(), language)
        val buf = FloatArray(CHUNK)
        // after the release, take what the source buffered up to that moment and no more
        while (session.samples < heldSamples() && session.samples < MAX_SAMPLES) {
            currentCoroutineContext().ensureActive()
            val n = source.read(buf)
            if (n < 0) break
            if (n == 0) continue
            val text = session.feed(buf, n)
            _phase.value = SpeechPhase.Listening(text, session.level)
        }
        source.close()
        if (session.samples < MIN_SAMPLES) return SpeechOutcome.TooShort
        _phase.value = SpeechPhase.Recognizing(session.text())
        val t0 = clock()
        val text = session.finish().trim()
        val audioMs = session.samples * 1000 / SAMPLE_RATE
        return if (text.isEmpty()) SpeechOutcome.NoSpeech else SpeechOutcome.Text(text, audioMs, clock() - t0)
    }

    private fun heldSamples(): Long {
        val end = stoppedAt
        return if (end == 0L) Long.MAX_VALUE else (end - openedAt).coerceAtLeast(0) * SAMPLE_RATE / 1000
    }

    companion object {
        /** The speech thread: loading, feeding and closing the recognizer all happen here. */
        val ASR: CoroutineDispatcher = Executors.newSingleThreadExecutor { Thread(it, "voxnexus-asr") }.asCoroutineDispatcher()

        /** 60 ms of audio per read. */
        const val CHUNK = SAMPLE_RATE * 60 / 1000

        /** A hold shorter than 0.5 s is a tap. */
        const val MIN_SAMPLES = SAMPLE_RATE / 2L

        /** A hold ends by itself after 60 s. */
        const val MAX_SAMPLES = SAMPLE_RATE * 60L
    }
}
