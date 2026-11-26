package ai.voxnexus.mt.demo.engine

/** Receives the translation so far; returning false stops the translation. Called on the engine thread. */
fun interface PartialListener {
    fun onPartial(text: String): Boolean
}

/** Raw result of one native call, built by the JNI layer. */
class NativeResult(
    val text: String,
    val nInputTokens: Int,
    val nOutputTokens: Int,
    val truncated: Boolean,
    val cancelled: Boolean,
    val encodeMs: Double,
    val firstTokenMs: Double,
    val decodeMs: Double,
    val totalMs: Double,
)

/** A failed engine call; [status] is one of the [Status] values. */
class VoxNexusMtException(val status: Int, message: String) : RuntimeException(message)

/** `enum voxnexus_mt_status` of voxnexus-mt.h. */
object Status {
    const val OK = 0
    const val INVALID_ARGUMENT = 1
    const val MODEL_LOAD = 2
    const val MODEL_UNSUPPORTED = 3
    const val LANGUAGE = 4
    const val INPUT_TOO_LONG = 5
    const val INFERENCE = 6
    const val CANCELLED = 7
}

/** What [Translator] needs from an engine; the native one is [NativeBackend], tests use a fake. */
interface TranslationBackend {
    val languages: List<String>

    /** Blocks until done; throws [VoxNexusMtException]. */
    fun translate(text: String, source: String, target: String, listener: PartialListener?): NativeResult

    /** Stops the running call, from any thread. */
    fun cancel()

    fun close()
}

/** Thin binding of app/src/main/cpp/voxnexus_mt_jni.cpp. All calls except [cancel] block. */
internal object NativeBridge {
    init {
        System.loadLibrary("voxnexus_mt_jni")
    }

    @JvmStatic external fun init(libDir: String, modelPath: String, nThreads: Int, nThreadsBatch: Int): Long
    @JvmStatic external fun free(handle: Long)
    @JvmStatic external fun languages(handle: Long): Array<String>
    @JvmStatic external fun translate(
        handle: Long,
        text: String,
        source: String,
        target: String,
        listener: PartialListener?,
    ): NativeResult
    @JvmStatic external fun cancel(handle: Long)
    @JvmStatic external fun version(): String
    @JvmStatic external fun cpuVariant(): String
}

/** One loaded model in the native engine. */
class NativeBackend private constructor(private val handle: Long) : TranslationBackend {
    override val languages: List<String> = NativeBridge.languages(handle).toList()

    override fun translate(text: String, source: String, target: String, listener: PartialListener?) =
        NativeBridge.translate(handle, text, source, target, listener)

    override fun cancel() = NativeBridge.cancel(handle)

    override fun close() = NativeBridge.free(handle)

    companion object {
        val engineVersion: String get() = NativeBridge.version()
        val cpuVariant: String get() = NativeBridge.cpuVariant()

        /** Loads a model; [nativeLibraryDir] is where the ggml CPU backends are found. Blocks. */
        fun open(nativeLibraryDir: String, modelPath: String): NativeBackend =
            // <= 0 lets the library choose the threads and cores for this phone
            NativeBackend(NativeBridge.init(nativeLibraryDir, modelPath, 0, 0))
    }
}
