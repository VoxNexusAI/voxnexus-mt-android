package ai.voxnexus.mt.demo.model

import ai.voxnexus.mt.demo.speech.SpeechLanguages
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
class AsrModelStoreTest {
    private val context = RuntimeEnvironment.getApplication()
    private val store = AsrModelStore(context, minModelBytes = 0)
    private val zh = (1..40).joinToString("\n") { "${'\u4e00' + it} $it" }
    private val en = (1..40).joinToString("\n") { "\u2581w$it $it" }

    private fun zip(name: String, entries: Map<String, String>): Uri {
        val f = File(context.cacheDir, name)
        ZipOutputStream(f.outputStream()).use { z ->
            for ((path, text) in entries) {
                z.putNextEntry(ZipEntry(path))
                z.write(text.toByteArray())
                z.closeEntry()
            }
        }
        return Uri.fromFile(f)
    }

    private fun model(dir: String, tokens: String, skip: String? = null) =
        AsrModelStore.FILES.filter { it != skip }.associate { f -> "$dir/$f" to (if (f == "tokens.txt") tokens else "$dir $f") }

    private fun expectRejected(kind: AsrModelException.Kind, uri: Uri) {
        try {
            store.stage(uri) {}
            fail("accepted")
        } catch (e: AsrModelException) {
            assertEquals(kind, e.kind)
        }
        assertFalse(File(context.noBackupFilesDir, "asr/.staging").exists())
    }

    @Test
    fun importsAChineseModelZipAndKeepsIt() {
        val staged = store.stage(zip("VoxNexus-ASR-zh-mnn.zip", model("VoxNexus-ASR-zh-mnn", zh))) {}
        assertEquals(SpeechLanguages.ZH, staged.language)
        val m = store.commit(staged)
        assertEquals(File(context.noBackupFilesDir, "asr/zh"), m.dir)
        assertEquals("VoxNexus-ASR-zh-mnn.zip", store.installed().getValue("zh").name.substringAfterLast('/'))
        assertEquals(PreparedModel.Source.IMPORTED, store.find("zh")?.source)
        // English is left alone (none, or the one a build with voxnexusMt.asrModels bundles)
        assertNotEquals(PreparedModel.Source.IMPORTED, store.installed()["en"]?.source)
        // the license files of the zip stay with the model
        assertEquals("VoxNexus-ASR-zh-mnn LICENSE", File(m.dir, "LICENSE").readText())
    }

    @Test
    fun anEnglishTokenListMakesAnEnglishModel() {
        val staged = store.stage(zip("en.zip", model("x", en))) {}
        assertEquals(SpeechLanguages.EN, staged.language)
    }

    @Test
    fun aZipWithoutEveryFileIsRejected() {
        expectRejected(AsrModelException.Kind.NOT_ASR_MODEL, zip("partial.zip", model("m", zh, skip = "joiner.mnn")))
        // the license files are part of the model
        expectRejected(AsrModelException.Kind.NOT_ASR_MODEL, zip("nolicense.zip", model("m", zh, skip = "LICENSE")))
    }

    @Test
    fun tinyModelFilesAreRefusedBeforeTheRuntimeSeesThem() {
        val strict = AsrModelStore(context, minModelBytes = 1000)
        try {
            strict.stage(zip("tiny.zip", model("m", zh))) {}
            fail("accepted")
        } catch (e: AsrModelException) {
            assertEquals(AsrModelException.Kind.NOT_ASR_MODEL, e.kind)
        }
    }

    @Test
    fun somethingElseIsRejected() {
        val f = File(context.cacheDir, "model.gguf").apply { writeText("GGUF and more") }
        expectRejected(AsrModelException.Kind.NOT_ASR_MODEL, Uri.fromFile(f))
    }

    @Test
    fun pathsInTheZipNeverLeaveTheModelDirectory() {
        val staged = store.stage(zip("evil.zip", model("../../../evil", zh))) {}
        assertTrue(AsrModelStore.complete(staged.dir))
        assertFalse(File(context.noBackupFilesDir.parentFile, "evil").exists())
    }

    @Test
    fun theStreamingModelWinsOverAnOfflineOne() {
        val entries = model("mnn-offline", zh) + model("mnn", zh)
        val staged = store.stage(zip("both.zip", entries)) {}
        assertEquals("mnn encoder.mnn", File(staged.dir, "encoder.mnn").readText())
    }
}
