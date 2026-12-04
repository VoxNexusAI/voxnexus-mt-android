package ai.voxnexus.mt.demo.speech

import ai.voxnexus.mt.demo.model.AsrModel
import ai.voxnexus.mt.demo.model.AsrModelException
import java.io.File

/**
 * What [SpeechSession] needs from a streaming recognizer; the native one is [SherpaRecognizer], tests use a fake.
 * Not thread-safe: every call comes from the speech thread ([SpeechInput.ASR]).
 */
interface SpeechRecognizer {
    /** Starts a new utterance and drops whatever the last one left. */
    fun begin()

    /** Feeds [count] samples of [samples] (16 kHz mono, -1..1) and decodes what it can. */
    fun accept(samples: FloatArray, count: Int)

    /** The text of the current segment so far. */
    fun text(): String

    /** True at a pause that ends a segment: take [text], then [reset]. */
    fun isEndpoint(): Boolean

    /** Starts the next segment of the same utterance. */
    fun reset()

    /** No more audio: decodes the rest, after which [text] holds the last segment. */
    fun finish()

    fun close()
}

/** Thin binding of app/src/main/cpp/voxnexus_asr_jni.c. Every call blocks. */
internal object AsrBridge {
    init {
        System.loadLibrary("voxnexus_asr_jni")
    }

    @JvmStatic external fun create(
        encoder: String,
        decoder: String,
        joiner: String,
        tokens: String,
        threads: Int,
        blankPenalty: Float,
    ): Long
    @JvmStatic external fun begin(handle: Long)
    @JvmStatic external fun accept(handle: Long, samples: FloatArray, n: Int)
    @JvmStatic external fun text(handle: Long): ByteArray
    @JvmStatic external fun isEndpoint(handle: Long): Boolean
    @JvmStatic external fun reset(handle: Long)
    @JvmStatic external fun finish(handle: Long)
    @JvmStatic external fun free(handle: Long)
}

/** A VoxNexus ASR model loaded in the VoxNexus-sherpa-mnn runtime. */
class SherpaRecognizer private constructor(private var handle: Long) : SpeechRecognizer {
    override fun begin() = AsrBridge.begin(handle)
    override fun accept(samples: FloatArray, count: Int) = AsrBridge.accept(handle, samples, count)
    override fun text(): String = AsrBridge.text(handle).decodeToString()
    override fun isEndpoint(): Boolean = AsrBridge.isEndpoint(handle)
    override fun reset() = AsrBridge.reset(handle)
    override fun finish() = AsrBridge.finish(handle)

    override fun close() {
        if (handle != 0L) AsrBridge.free(handle)
        handle = 0
    }

    companion object {
        /** Threads of the recognizer, as in the VoxNexus ASR demo apps; the translation engine is idle meanwhile. */
        private const val THREADS = 2

        /** Loads [model]; throws [AsrModelException] ([AsrModelException.Kind.LOAD]) when the runtime rejects it. */
        fun open(model: AsrModel): SherpaRecognizer {
            fun path(name: String) = File(model.dir, name).path
            val handle = AsrBridge.create(
                path("encoder.mnn"), path("decoder.mnn"), path("joiner.mnn"), path("tokens.txt"),
                THREADS,
                // the decoding settings of the model cards: the Chinese model drops fewer characters this way
                if (model.language == SpeechLanguages.ZH) 0.6f else 0f,
            )
            if (handle == 0L) throw AsrModelException(AsrModelException.Kind.LOAD)
            return SherpaRecognizer(handle)
        }
    }
}
