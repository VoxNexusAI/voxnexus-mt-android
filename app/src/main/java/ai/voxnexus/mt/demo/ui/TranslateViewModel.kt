package ai.voxnexus.mt.demo.ui

import ai.voxnexus.mt.demo.R
import ai.voxnexus.mt.demo.VnmtApp
import ai.voxnexus.mt.demo.engine.EngineRepository
import ai.voxnexus.mt.demo.engine.ModelState
import ai.voxnexus.mt.demo.engine.Translation
import ai.voxnexus.mt.demo.engine.Translator
import ai.voxnexus.mt.demo.model.AsrModel
import ai.voxnexus.mt.demo.model.AsrModelException
import ai.voxnexus.mt.demo.speech.AsrImportResult
import ai.voxnexus.mt.demo.speech.AsrRepository
import ai.voxnexus.mt.demo.speech.AudioSource
import ai.voxnexus.mt.demo.speech.MicSource
import ai.voxnexus.mt.demo.speech.SpeechInput
import ai.voxnexus.mt.demo.speech.SpeechLanguages
import ai.voxnexus.mt.demo.speech.SpeechOutcome
import ai.voxnexus.mt.demo.speech.SpeechPhase
import ai.voxnexus.mt.demo.speech.WavSource
import android.app.Application
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File

data class UiState(
    val pair: LanguagePair,
    val input: String = "",
    val output: String = "",
    /** Target language of [output]; it stays with the result when the pair changes afterwards. */
    val outputLanguage: String? = null,
    val running: Boolean = false,
    val result: Translation? = null,
    val error: UiText? = null,
    /** Dark theme, switched on in the app; the app starts light whatever the system theme is. */
    val dark: Boolean = false,
    /** Hold to speak: listening or recognizing while not idle. */
    val speech: SpeechPhase = SpeechPhase.Idle,
    /** A dialog about speech input, opened by a press on the speak button. */
    val dialog: SpeechDialog? = null,
) {
    /** A translation or a hold is running: the languages and the input stay as they are. */
    val busy: Boolean get() = running || speech != SpeechPhase.Idle

    /** Speech input is offered for the source language (Chinese (Simplified) or English). */
    val speechSupported: Boolean get() = SpeechLanguages.model(pair.source) != null
}

/** Why a press on the speak button opened a dialog instead of listening. */
enum class SpeechDialog {
    /** The source language has no open-source speech model: the VoxHub SDK covers it. */
    UNSUPPORTED,

    /** The speech model of the source language is not on the phone yet. */
    NO_MODEL,

    /** The microphone permission was denied for good: only the app settings can give it back. */
    PERMISSION,
}

class TranslateViewModel(app: Application, private val saved: SavedStateHandle) : AndroidViewModel(app) {
    private val engine: EngineRepository = (app as VnmtApp).engine
    private val asr: AsrRepository = (app as VnmtApp).asr
    private val prefs = app.getSharedPreferences("vnmt", Context.MODE_PRIVATE)

    val model: StateFlow<ModelState> = engine.state
    val importErrors: SharedFlow<Throwable> = engine.importErrors
    val asrModels: StateFlow<Map<String, AsrModel>> = asr.models
    val asrImporting: StateFlow<Float?> = asr.importing
    val asrImports: SharedFlow<AsrImportResult> = asr.imports

    private val _ui = MutableStateFlow(
        UiState(
            pair = LanguagePair(
                prefs.getString(KEY_SOURCE, null) ?: LanguagePair.DEFAULT.source,
                prefs.getString(KEY_TARGET, null) ?: LanguagePair.DEFAULT.target,
            ),
            input = saved[KEY_INPUT] ?: "",
            dark = prefs.getBoolean(KEY_DARK, false),
        )
    )
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    private var job: Job? = null
    private val speech = SpeechInput(viewModelScope)

    init {
        engine.start()
        asr.refresh()
        viewModelScope.launch { speech.phase.collect { p -> _ui.update { it.copy(speech = p) } } }
        // load the speech model of the source language before the first hold
        viewModelScope.launch {
            _ui.map { SpeechLanguages.model(it.pair.source) }.distinctUntilChanged().collect { l -> l?.let(asr::preload) }
        }
        viewModelScope.launch { asr.models.collect { _ui.value.let { s -> SpeechLanguages.model(s.pair.source)?.let(asr::preload) } } }
        // keep the pair supported by whichever model gets loaded
        viewModelScope.launch {
            engine.state.collect { state ->
                if (state is ModelState.Ready) {
                    _ui.update { it.copy(pair = it.pair.supportedBy(state.info.languages)) }
                    savePair()
                }
            }
        }
    }

    private val translator: Translator? get() = (engine.state.value as? ModelState.Ready)?.translator

    fun setInput(text: String) {
        val t = text.take(MAX_INPUT_CHARS)
        saved[KEY_INPUT] = t
        _ui.update { it.copy(input = t) }
    }

    fun clearInput() {
        if (_ui.value.busy) return
        setInput("")
        _ui.update { it.copy(output = "", result = null, error = null, outputLanguage = null) }
    }

    fun swap() {
        if (_ui.value.busy) return
        // the translation becomes the new input, like a conversation turning around
        val s = _ui.value
        if (s.output.isNotBlank() && s.error == null) setInput(s.output)
        _ui.update { it.copy(pair = it.pair.swapped(), output = "", result = null, outputLanguage = null, error = null) }
        savePair()
    }

    fun pick(side: LanguagePair.Side, code: String) {
        if (_ui.value.busy) return
        _ui.update { it.copy(pair = it.pair.pick(side, code)) }
        savePair()
    }

    /** Switches between the light (default) and the dark theme; the choice is kept. */
    fun toggleTheme() {
        val dark = !_ui.value.dark
        _ui.update { it.copy(dark = dark) }
        prefs.edit { putBoolean(KEY_DARK, dark) }
    }

    fun retryModel() = engine.retry()

    fun importModel(uri: Uri) {
        if (_ui.value.running) translator?.cancel()
        engine.import(uri)
    }

    fun importSpeechModel(uri: Uri) = asr.import(uri)

    /** Translate, or stop the running translation. */
    fun translateOrStop() {
        if (_ui.value.running) stop() else if (_ui.value.speech == SpeechPhase.Idle) translate()
    }

    // -----------------------------------------------------------------------------------------
    // Hold to speak, release to translate

    /**
     * The dialog a press on the speak button opens instead of listening, or null when it can listen (the
     * microphone permission is MainActivity's part).
     */
    fun speechBlocker(): SpeechDialog? {
        val language = SpeechLanguages.model(_ui.value.pair.source) ?: return SpeechDialog.UNSUPPORTED
        return if (language in asr.models.value) null else SpeechDialog.NO_MODEL
    }

    fun showDialog(dialog: SpeechDialog) = _ui.update { it.copy(dialog = dialog) }

    fun dismissDialog() = _ui.update { it.copy(dialog = null) }

    /** The finger is down on the speak button (and the permission is there): listen. */
    fun startSpeech(source: AudioSource = MicSource()) {
        val s = _ui.value
        if (s.busy || translator == null) return
        val language = SpeechLanguages.model(s.pair.source) ?: return
        _ui.update { it.copy(error = null) }
        speech.start(source, language, { asr.recognizer(language) }) { outcome ->
            viewModelScope.launch { onSpeech(outcome) }
        }
    }

    /** The finger is up, or the hold was interrupted: recognize what was said and translate it. */
    fun stopSpeech() = speech.stop()

    /** A microphone permission request was denied; [forGood] when Android will not ask again. */
    fun micDenied(forGood: Boolean) {
        if (forGood) showDialog(SpeechDialog.PERMISSION)
        else _ui.update { it.copy(error = UiText(R.string.speech_permission)) }
    }

    private fun onSpeech(outcome: SpeechOutcome) {
        when (outcome) {
            is SpeechOutcome.Text -> {
                setInput(outcome.text)
                translate()
            }
            SpeechOutcome.TooShort -> _ui.update { it.copy(error = UiText(R.string.speech_too_short)) }
            SpeechOutcome.NoSpeech -> _ui.update { it.copy(error = UiText(R.string.speech_no_speech)) }
            is SpeechOutcome.Failed -> {
                val e = outcome.error
                Log.e(EngineRepository.LOG_TAG, "speech input failed", e)
                if (e is AsrModelException && e.kind == AsrModelException.Kind.NO_MODEL) {
                    asr.refresh()
                    showDialog(SpeechDialog.NO_MODEL)
                } else {
                    _ui.update { it.copy(error = Messages.speech(e)) }
                }
            }
        }
    }

    fun stop() {
        translator?.cancel()
    }

    private fun translate() {
        val s = _ui.value
        if (s.input.isBlank() || translator == null) return
        job = viewModelScope.launch { run(s.input, s.pair, cancelAfterMs = null) }
    }

    /** Runs one translation through the same path as the Translate button and shows it. */
    private suspend fun run(text: String, pair: LanguagePair, cancelAfterMs: Long?): Translation? {
        val tr = translator ?: return null
        _ui.update { it.copy(running = true, output = "", outputLanguage = pair.target, result = null, error = null) }
        val canceller = cancelAfterMs?.let { ms -> viewModelScope.launch { delay(ms); tr.cancel() } }
        return try {
            val r = tr.translate(text.trim(), pair.source, pair.target) { partial -> _ui.update { it.copy(output = partial) } }
            val error = r.failure?.let { Messages.translation(it) }
            _ui.update { it.copy(output = r.text, result = r.takeIf { error == null }, error = error, running = false) }
            r
        } catch (e: CancellationException) {
            _ui.update { it.copy(running = false) }
            throw e
        } catch (e: Exception) {
            Log.e(EngineRepository.LOG_TAG, "translation failed", e)
            _ui.update { it.copy(error = Messages.translation(e), running = false) }
            null
        } finally {
            canceller?.cancel()
        }
    }

    // -----------------------------------------------------------------------------------------
    // Debug builds only (see MainActivity): runs the cases of a TSV file from the app's external
    // files dir (format: TestCases) and logs every result, so a test script can drive the real UI path.

    /**
     * Speech without speaking: recognizes a WAV file from the app's external files dir (16 kHz, mono, 16-bit) as a
     * hold in [source] would, shows it like one, translates the text to [target] and logs both results.
     */
    fun runSpeech(fileName: String, source: String, target: String) {
        job?.cancel()
        translator?.cancel()
        job = viewModelScope.launch {
            val state = engine.state.first { it is ModelState.Ready || it is ModelState.Failed || it is ModelState.NoModel }
            val language = SpeechLanguages.model(source)
            if (state !is ModelState.Ready || language == null) {
                Log.i(EngineRepository.LOG_TAG, "VNMT_DONE " + JSONObject().put("error", "model not ready or no speech for $source"))
                return@launch
            }
            val pair = LanguagePair(source, target)
            _ui.update { it.copy(pair = pair, error = null) }
            val file = File(getApplication<Application>().getExternalFilesDir(null), File(fileName).name)
            val done = CompletableDeferred<SpeechOutcome>()
            speech.start(WavSource(file), language, { asr.recognizer(language) }) { done.complete(it) }
            val outcome = done.await()
            val json = JSONObject().put("file", file.name).put("source", source)
            when (outcome) {
                is SpeechOutcome.Text -> json.put("text", outcome.text).put("audio_ms", outcome.audioMs)
                    .put("recognize_ms", outcome.recognizeMs)
                is SpeechOutcome.Failed -> json.put("error", outcome.error.toString())
                else -> json.put("error", outcome.toString())
            }
            Log.i(EngineRepository.LOG_TAG, "VNMT_SPEECH $json")
            if (outcome is SpeechOutcome.Text) {
                setInput(outcome.text)
                val r = run(outcome.text, pair, cancelAfterMs = null)
                val result = JSONObject().put("id", file.name).put("source", source).put("target", target)
                if (r == null) result.put("error", "exception") else result.put("text", r.text).put("wall_ms", r.wallMs)
                Log.i(EngineRepository.LOG_TAG, "VNMT_RESULT $result")
            } else {
                onSpeech(outcome) // shown as after a real hold
            }
            savePair()
            Log.i(EngineRepository.LOG_TAG, "VNMT_DONE " + JSONObject().put("speech", 1))
        }
    }

    fun runCases(fileName: String) {
        job?.cancel()
        translator?.cancel()
        job = viewModelScope.launch {
            val state = engine.state.first { it is ModelState.Ready || it is ModelState.Failed || it is ModelState.NoModel }
            if (state !is ModelState.Ready) {
                Log.i(EngineRepository.LOG_TAG, "VNMT_DONE " + JSONObject().put("error", "model not ready"))
                return@launch
            }
            // only a plain file name: the hook must not read outside the app's own directory
            val file = File(getApplication<Application>().getExternalFilesDir(null), File(fileName).name)
            val cases = runCatching { TestCases.parse(file.readLines()) }.getOrElse {
                Log.i(EngineRepository.LOG_TAG, "VNMT_DONE " + JSONObject().put("error", "cannot read ${file.name}"))
                return@launch
            }
            for (c in cases) {
                val pair = LanguagePair(c.source, c.target)
                setInput(c.text)
                _ui.update { it.copy(pair = pair) }
                val r = run(c.text, pair, c.cancelAfterMs)
                val json = JSONObject().put("id", c.id).put("source", c.source).put("target", c.target)
                if (r == null) {
                    json.put("error", "exception")
                } else {
                    json.put("text", r.text)
                        .put("cancelled", r.cancelled)
                        .put("truncated", r.truncated)
                        .put("input_tokens", r.inputTokens)
                        .put("output_tokens", r.outputTokens)
                        .put("encode_ms", r.encodeMs)
                        .put("first_token_ms", r.firstTokenMs)
                        .put("decode_ms", r.decodeMs)
                        .put("wall_ms", r.wallMs)
                        .put("tok_s", r.tokensPerSecond)
                    r.failure?.let { json.put("error", it.message) }
                }
                Log.i(EngineRepository.LOG_TAG, "VNMT_RESULT $json")
            }
            savePair()
            Log.i(EngineRepository.LOG_TAG, "VNMT_DONE " + JSONObject().put("cases", cases.size))
        }
    }

    private fun savePair() {
        val p = _ui.value.pair
        prefs.edit { putString(KEY_SOURCE, p.source).putString(KEY_TARGET, p.target) }
    }

    override fun onCleared() {
        speech.cancel()
        translator?.cancel()
    }

    private companion object {
        const val KEY_SOURCE = "source"
        const val KEY_TARGET = "target"
        const val KEY_DARK = "dark"
        const val KEY_INPUT = "input"
        const val MAX_INPUT_CHARS = 5000
    }
}
