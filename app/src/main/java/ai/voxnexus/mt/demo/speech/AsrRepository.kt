package ai.voxnexus.mt.demo.speech

import ai.voxnexus.mt.demo.engine.EngineRepository
import ai.voxnexus.mt.demo.model.AsrModel
import ai.voxnexus.mt.demo.model.AsrModelException
import ai.voxnexus.mt.demo.model.AsrModelStore
import android.app.Application
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The end of a speech model import: the model, or why it failed. */
sealed interface AsrImportResult {
    data class Imported(val model: AsrModel) : AsrImportResult
    data class Failed(val error: Throwable) : AsrImportResult
}

/**
 * The speech models on the phone and the one recognizer kept loaded (the last language used); owned by
 * [ai.voxnexus.mt.demo.VnmtApp]. Loading and closing happen on the speech thread ([SpeechInput.ASR]).
 */
class AsrRepository(app: Application) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val store = AsrModelStore(app)

    private val _models = MutableStateFlow<Map<String, AsrModel>>(emptyMap())
    /** Installed models by language ("zh", "en"). */
    val models: StateFlow<Map<String, AsrModel>> = _models.asStateFlow()

    private val _importing = MutableStateFlow<Float?>(null)
    /** Progress (0..1) of a running import, or null. */
    val importing: StateFlow<Float?> = _importing.asStateFlow()

    private val _imports = MutableSharedFlow<AsrImportResult>(extraBufferCapacity = 1)
    val imports: SharedFlow<AsrImportResult> = _imports.asSharedFlow()

    /** Only touched on the speech thread. */
    private var loaded: Pair<String, SherpaRecognizer>? = null

    fun refresh() {
        scope.launch { _models.value = store.installed() }
    }

    /** The recognizer for [language], loading its model if needed; throws [AsrModelException]. */
    suspend fun recognizer(language: String): SpeechRecognizer = withContext(SpeechInput.ASR) {
        loaded?.let { (l, r) -> if (l == language) return@withContext r }
        val model = store.find(language) ?: throw AsrModelException(AsrModelException.Kind.NO_MODEL)
        unload()
        val r = SherpaRecognizer.open(model)
        loaded = language to r
        Log.i(EngineRepository.LOG_TAG, "speech model ${model.language} loaded: ${model.name} (${model.source})")
        r
    }

    /** Loads the model of [language] in the background, so that the first hold starts at once. */
    fun preload(language: String) {
        if (language !in _models.value) return
        scope.launch {
            try {
                recognizer(language)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(EngineRepository.LOG_TAG, "speech model $language could not be loaded", e)
            }
        }
    }

    /** Imports a model zip picked by the user; the runtime must load it before it replaces the current model. */
    fun import(uri: Uri) {
        scope.launch {
            _importing.value = 0f
            val result = try {
                val staged = store.stage(uri) { _importing.value = it }
                withContext(SpeechInput.ASR) {
                    try {
                        SherpaRecognizer.open(staged).close()
                    } catch (e: Throwable) {
                        store.discard()
                        throw e
                    }
                    unload()
                }
                AsrImportResult.Imported(store.commit(staged))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.e(EngineRepository.LOG_TAG, "speech model import failed", e)
                AsrImportResult.Failed(e)
            } finally {
                _importing.value = null
            }
            _models.value = store.installed()
            _imports.tryEmit(result)
        }
    }

    private fun unload() {
        loaded?.second?.close()
        loaded = null
    }
}
