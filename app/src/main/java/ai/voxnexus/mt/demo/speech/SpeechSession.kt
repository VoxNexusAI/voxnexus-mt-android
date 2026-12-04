package ai.voxnexus.mt.demo.speech

import kotlin.math.log10
import kotlin.math.sqrt

/** The sample rate of the VoxNexus ASR models and of everything the app records. */
const val SAMPLE_RATE = 16000

/**
 * Speech input exists for these source languages only: the open-source VoxNexus ASR models cover Mandarin (written
 * in simplified characters) and English. Other languages, Traditional Chinese included, point to the VoxHub SDK.
 */
object SpeechLanguages {
    const val ZH = "zh"
    const val EN = "en"

    /** Translation language code -> ASR model language. */
    private val MODELS = mapOf("zh-Hans" to ZH, "en" to EN)

    /** The ASR model language for a translation source language, or null when speech input is not offered. */
    fun model(code: String): String? = MODELS[code]

    /** The translation language code of an ASR model language. */
    fun code(model: String): String = MODELS.entries.first { it.value == model }.key

    val ALL: List<String> = MODELS.values.toList()
}

/**
 * One hold of the speak button: feeds the audio to [recognizer], keeps the segments it ends at pauses and joins
 * them, Chinese without spaces and English with one. Pure logic, tested with a fake recognizer.
 */
class SpeechSession(private val recognizer: SpeechRecognizer, private val language: String) {
    private val segments = mutableListOf<String>()

    /** Samples fed so far. */
    var samples = 0L
        private set

    /** Input level of the last chunk, 0..1 ([Level]). */
    var level = 0f
        private set

    init {
        recognizer.begin()
    }

    /** Feeds [count] samples of [buf]; returns the text so far. */
    fun feed(buf: FloatArray, count: Int): String {
        samples += count
        level = Level.of(buf, count)
        recognizer.accept(buf, count)
        if (recognizer.isEndpoint()) {
            keep(recognizer.text())
            recognizer.reset()
        }
        return text()
    }

    /** Finished segments and the current one. */
    fun text(): String = join(segments + listOfNotNull(clean(recognizer.text())))

    /**
     * No more audio: adds [TAIL_SAMPLES] of silence, without which a streaming model drops the last words, and
     * returns the whole text.
     */
    fun finish(): String {
        val tail = FloatArray(TAIL_SAMPLES)
        recognizer.accept(tail, tail.size)
        recognizer.finish()
        keep(recognizer.text())
        return join(segments)
    }

    private fun keep(text: String) {
        clean(text)?.let { segments += it }
    }

    private fun clean(text: String): String? = text.trim().takeIf { it.isNotEmpty() }

    private fun join(parts: List<String>): String = parts.joinToString(if (language == SpeechLanguages.ZH) "" else " ")

    companion object {
        /** 1.5 s, as the VoxNexus ASR demo apps pad the end of an utterance. */
        const val TAIL_SAMPLES = SAMPLE_RATE * 3 / 2
    }
}

/** The input level shown on the speak button. */
object Level {
    /** 0..1 from the RMS of a chunk: -60 dBFS and below is 0, -12 dBFS and above is 1. */
    fun of(buf: FloatArray, count: Int): Float {
        if (count <= 0) return 0f
        var sum = 0.0
        for (i in 0 until count) sum += buf[i].toDouble() * buf[i]
        val rms = sqrt(sum / count)
        if (rms <= 0.0) return 0f
        val db = 20 * log10(rms)
        return ((db + 60) / 48).toFloat().coerceIn(0f, 1f)
    }
}
