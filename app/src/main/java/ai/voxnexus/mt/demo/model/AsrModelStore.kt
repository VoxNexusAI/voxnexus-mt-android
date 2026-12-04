package ai.voxnexus.mt.demo.model

import ai.voxnexus.mt.demo.BuildConfig
import ai.voxnexus.mt.demo.speech.SpeechLanguages
import android.content.Context
import android.net.Uri
import android.os.storage.StorageManager
import android.provider.OpenableColumns
import org.json.JSONObject
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.ZipException
import java.util.zip.ZipInputStream

/** A VoxNexus ASR model on the phone: [dir] holds [AsrModelStore.FILES]; [language] is "zh" or "en". */
data class AsrModel(
    val language: String,
    val dir: File,
    val name: String,
    val bytes: Long,
    val source: PreparedModel.Source,
)

/** Why a speech model is missing or was rejected; the UI maps [kind] to a message. */
class AsrModelException(val kind: Kind, val bytes: Long = 0, cause: Throwable? = null) :
    IOException("speech model: $kind ($bytes bytes)", cause) {
    enum class Kind { NO_MODEL, NOT_ASR_MODEL, NOT_ENOUGH_SPACE, IO, LOAD }
}

/**
 * The VoxNexus ASR models (VoxNexus-ASR-zh-28M-v1, VoxNexus-ASR-en-24M-v1 on Hugging Face), one per language, found in
 * this order:
 * 1. debug builds only: the files of the model zip pushed to the app's external files dir, for example
 *    `adb push zh /sdcard/Android/data/ai.voxnexus.mt.demo/files/asr/zh`
 * 2. a model zip the user imported ([stage], [commit]): `noBackupFilesDir/asr/<language>/`
 * 3. a model bundled at build time (voxnexusMt.asrModels): `assets/asr/<language>/`, copied once to private storage
 *    because the runtime loads files by path
 *
 * Every model keeps the LICENSE and NOTICE of its zip, which the VoxNexus ASR Community License asks to ship with it.
 */
class AsrModelStore(
    private val context: Context,
    /**
     * The smallest .mnn file an import accepts. The runtime crashes on a file that is not a model instead of reporting
     * it, so an import checks this before it loads the model once.
     */
    private val minModelBytes: Long = MIN_MODEL_BYTES,
) {
    private val root = File(context.noBackupFilesDir, "asr")
    private val staging = File(root, ".staging")

    /** The model for [language], copying a bundled one out of the APK if needed; null if there is none. */
    fun find(language: String): AsrModel? = pushed(language) ?: imported(language) ?: bundled(language, copy = true)

    /** The models that [find] would load, without copying anything. */
    fun installed(): Map<String, AsrModel> =
        SpeechLanguages.ALL.mapNotNull { l -> (pushed(l) ?: imported(l) ?: bundled(l, copy = false))?.let { l to it } }.toMap()

    /**
     * Unpacks a model zip picked by the user (VoxNexus-ASR-zh-mnn.zip or VoxNexus-ASR-en-mnn.zip) into a staging
     * directory and checks it; [commit] makes it the model of its language. Only the expected files are taken from
     * the zip, by name, so its paths never matter.
     */
    fun stage(uri: Uri, onProgress: (Float) -> Unit): AsrModel {
        val resolver = context.contentResolver
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "speech model"
        var size = -1L
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                c.getString(0)?.let { name = it }
                if (!c.isNull(1)) size = c.getLong(1)
            }
        }
        // the weights hardly compress: the unpacked model is about the size of the zip
        if (size > 0) ensureSpace(size + size / 4)
        staging.deleteRecursively()
        staging.mkdirs()
        var ok = false
        try {
            val input = resolver.openInputStream(uri) ?: throw AsrModelException(AsrModelException.Kind.IO)
            var total = 0L
            CountingStream(input) { read -> if (size > 0) onProgress((read.toFloat() / size).coerceAtMost(1f)) }.use { counted ->
                ZipInputStream(counted.buffered()).use { zip ->
                    while (true) {
                        val entry = zip.nextEntry ?: break
                        val base = entry.name.substringAfterLast('/')
                        if (entry.isDirectory || base !in FILES || "offline" in entry.name) continue
                        val target = File(staging, base)
                        if (target.exists()) continue
                        target.outputStream().use { out ->
                            val buf = ByteArray(1 shl 16)
                            while (true) {
                                val n = zip.read(buf)
                                if (n < 0) break
                                total += n
                                if (total > MAX_BYTES) throw AsrModelException(AsrModelException.Kind.NOT_ASR_MODEL, total)
                                out.write(buf, 0, n)
                            }
                            out.fd.sync()
                        }
                    }
                }
            }
            val tooSmall = FILES.filter { it.endsWith(".mnn") }.any { File(staging, it).length() < minModelBytes }
            if (!complete(staging) || tooSmall) throw AsrModelException(AsrModelException.Kind.NOT_ASR_MODEL)
            val model = AsrModel(languageOf(File(staging, "tokens.txt")), staging, name, total, PreparedModel.Source.IMPORTED)
            ok = true
            return model
        } catch (e: AsrModelException) {
            throw e
        } catch (e: ZipException) {
            throw AsrModelException(AsrModelException.Kind.NOT_ASR_MODEL, cause = e)
        } catch (e: IOException) {
            throw AsrModelException(AsrModelException.Kind.IO, cause = e)
        } finally {
            if (!ok) staging.deleteRecursively()
        }
    }

    /** Makes the staged model the imported model of its language, replacing an earlier import. */
    fun commit(staged: AsrModel): AsrModel {
        val dir = File(root, staged.language)
        dir.deleteRecursively()
        if (!staging.renameTo(dir)) throw AsrModelException(AsrModelException.Kind.IO)
        File(dir, INFO).writeText(JSONObject().put("name", staged.name).put("size", staged.bytes).toString())
        return staged.copy(dir = dir)
    }

    fun discard() {
        staging.deleteRecursively()
    }

    private fun pushed(language: String): AsrModel? {
        if (!BuildConfig.DEBUG) return null      // never load unchecked files from shared storage in release
        val dir = context.getExternalFilesDir(null)?.let { File(it, "asr/$language") } ?: return null
        if (!complete(dir)) return null
        return AsrModel(language, dir, "asr/$language", sizeOf(dir), PreparedModel.Source.PUSHED)
    }

    private fun imported(language: String): AsrModel? {
        val dir = File(root, language)
        val info = File(dir, INFO)
        if (!complete(dir) || !info.isFile) return null
        val json = runCatching { JSONObject(info.readText()) }.getOrNull() ?: return null
        return AsrModel(language, dir, json.optString("name", language), sizeOf(dir), PreparedModel.Source.IMPORTED)
    }

    /**
     * The model bundled in assets/asr/<language>/, described by its asr.json (written by the prepareAsrAssets Gradle
     * task: the zip name and each file's size and SHA-256). With [copy], copies it to private storage unless the copy
     * there matches.
     */
    private fun bundled(language: String, copy: Boolean): AsrModel? {
        val manifestText = try {
            context.assets.open("$ASSET_DIR/$language/$MANIFEST").use { it.readBytes().decodeToString() }
        } catch (e: IOException) {
            return null
        }
        val manifest = JSONObject(manifestText)
        val files = manifest.getJSONObject("files")
        val bytes = files.keys().asSequence().sumOf { files.getJSONObject(it).getLong("size") }
        val name = manifest.optString("name", language)
        val dir = File(root, "bundled-$language")
        val model = AsrModel(language, dir, name, bytes, PreparedModel.Source.BUNDLED)
        if (!copy) return model
        val marker = File(dir, MANIFEST)
        if (complete(dir) && marker.isFile && marker.readText() == manifestText) return model

        dir.deleteRecursively()
        dir.mkdirs()
        ensureSpace(bytes)
        for (file in files.keys()) {
            val expected = files.getJSONObject(file)
            val digest = MessageDigest.getInstance("SHA-256")
            val target = File(dir, file)
            context.assets.open("$ASSET_DIR/$language/$file").use { input ->
                target.outputStream().use { out ->
                    val buf = ByteArray(1 shl 16)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        digest.update(buf, 0, n)
                        out.write(buf, 0, n)
                    }
                    out.fd.sync()
                }
            }
            val sha = digest.digest().joinToString("") { "%02x".format(it) }
            if (target.length() != expected.getLong("size") || sha != expected.getString("sha256")) {
                dir.deleteRecursively()
                throw AsrModelException(AsrModelException.Kind.IO, target.length())
            }
        }
        marker.writeText(manifestText)
        return model
    }

    private fun ensureSpace(size: Long) {
        root.mkdirs()
        val storage = context.getSystemService(StorageManager::class.java)
        val free = runCatching { storage.getAllocatableBytes(storage.getUuidForPath(root)) }.getOrDefault(Long.MAX_VALUE)
        val needed = size + SPACE_MARGIN
        if (free < needed) throw AsrModelException(AsrModelException.Kind.NOT_ENOUGH_SPACE, needed)
    }

    private class CountingStream(input: InputStream, private val onRead: (Long) -> Unit) : FilterInputStream(input) {
        private var count = 0L

        override fun read(): Int = super.read().also { if (it >= 0) onRead(++count) }

        override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also {
            if (it > 0) {
                count += it
                onRead(count)
            }
        }
    }

    companion object {
        /** The files of a model zip that the app uses and keeps. */
        val FILES = listOf("encoder.mnn", "decoder.mnn", "joiner.mnn", "tokens.txt", "LICENSE", "NOTICE")

        const val ASSET_DIR = "asr"
        private const val MANIFEST = "asr.json"
        private const val INFO = "imported.json"
        private const val SPACE_MARGIN = 32L shl 20
        private const val MIN_MODEL_BYTES = 64L shl 10

        /** No VoxNexus ASR model comes near this; a zip that unpacks to more is something else. */
        private const val MAX_BYTES = 512L shl 20

        fun complete(dir: File): Boolean = FILES.all { File(dir, it).let { f -> f.isFile && f.length() > 0 } }

        private fun sizeOf(dir: File): Long = FILES.sumOf { File(dir, it).length() }

        /** "zh" when the token list holds Chinese characters (the Chinese model has thousands), else "en". */
        fun languageOf(tokens: File): String {
            val cjk = tokens.readText().count { it in '\u4e00'..'\u9fff' }
            return if (cjk >= 16) SpeechLanguages.ZH else SpeechLanguages.EN
        }
    }
}
