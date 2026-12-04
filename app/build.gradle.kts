import groovy.json.JsonOutput
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.security.MessageDigest
import java.util.Properties
import java.util.zip.ZipFile

// Kotlin is built into AGP 9; the root build script pins the Kotlin Gradle plugin version.
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Build-time settings come from -P<name>=... or from local.properties (never committed).
// Relative paths are resolved against the repository root.
//   voxnexusMt.model  GGUF to bundle into the APK, with LICENSE, NOTICE and GEMMA_TERMS of the model
//                     repository in the same directory (optional: without it the app asks the user to
//                     import a model on first launch)
//   voxnexusMt.dir    voxnexus-mt.cpp source tree (default: the third_party submodule)
//   voxnexusMt.asrModels  directory with VoxNexus-ASR-zh-mnn.zip and/or VoxNexus-ASR-en-mnn.zip, the speech models
//                     to bundle (optional: without them the app asks the user to import one on the first hold)
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.isFile) f.inputStream().use { load(it) }
}
// A -P value wins even when empty, so `-PvoxnexusMt.model=` builds without a model despite local.properties.
fun setting(name: String): String? {
    (findProperty(name) as String?)?.let { return it.takeIf { v -> v.isNotBlank() } }
    return localProps.getProperty(name)?.takeIf { it.isNotBlank() }
}

val engineDir: File = rootProject.file(setting("voxnexusMt.dir") ?: "third_party/voxnexus-mt.cpp")
// prebuilt speech recognition runtime, unpacked by tools/asr/fetch_sherpa_mnn.py
val sherpaMnnDir: File = rootProject.file("third_party/sherpa-mnn")
val sherpaMnnVersion: String = File(sherpaMnnDir, "VERSION").takeIf { it.isFile }?.readText()?.trim()?.removePrefix("v")
    ?: throw GradleException("third_party/sherpa-mnn is missing: run `python tools/asr/fetch_sherpa_mnn.py`")
val bundledModel: File? = setting("voxnexusMt.model")?.let { rootProject.file(it) }
val bundledAsrModels: File? = setting("voxnexusMt.asrModels")?.let { rootProject.file(it) }

// Release signing: keystore.properties at the repository root (never committed) or the environment
// (VNMT_KEYSTORE_FILE, VNMT_KEYSTORE_PASSWORD, VNMT_KEY_ALIAS, VNMT_KEY_PASSWORD). Without either the
// release APK is left unsigned.
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.isFile) f.inputStream().use { load(it) }
}
fun signing(prop: String, env: String): String? =
    keystoreProps.getProperty(prop)?.takeIf { it.isNotBlank() } ?: System.getenv(env)?.takeIf { it.isNotBlank() }
val releaseKeystore = signing("storeFile", "VNMT_KEYSTORE_FILE")

// Version from the latest vX.Y.Z tag: versionName is `git describe` without the "v" (for example 0.2.0, or
// 0.2.0-3-gabc1234 three commits later, with -dirty for local changes), versionCode is X * 10000 + Y * 100 + Z.
// Without git or a tag the build is 0.1.0-dev.
fun git(vararg args: String): String? = runCatching {
    providers.exec {
        commandLine("git", *args)
        workingDir = rootDir
        isIgnoreExitValue = true
    }.standardOutput.asText.get().trim().ifEmpty { null }
}.getOrNull()
val gitDescribe = git("describe", "--tags", "--match", "v[0-9]*.[0-9]*.[0-9]*", "--dirty")
val releaseVersion = gitDescribe?.removePrefix("v")?.substringBefore('-') ?: "0.1.0"
val appVersionCode = releaseVersion.split('.').map { it.toInt() }.let { (x, y, z) -> x * 10000 + y * 100 + z }
val appVersionName = gitDescribe?.removePrefix("v") ?: "$releaseVersion-dev"

// The CPU backend is built in several variants and the best one for the phone is picked at run time.
val ggmlCpuVariants = listOf(
    "android_armv8.0_1", "android_armv8.2_1", "android_armv8.2_2", "android_armv8.6_1",
    "android_armv9.0_1", "android_armv9.2_1", "android_armv9.2_2",
)

android {
    namespace = "ai.voxnexus.mt.demo"
    // Compose 1.13 (BOM 2026.11.01) needs the Android 17 QPR1 APIs, SDK platform android-37.1.
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }
    ndkVersion = "29.0.14206865"

    defaultConfig {
        applicationId = "ai.voxnexus.mt.demo"
        minSdk = 28
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersionName
        buildConfigField("String", "SHERPA_MNN_VERSION", "\"$sherpaMnnVersion\"")

        ndk { abiFilters += "arm64-v8a" }

        externalNativeBuild {
            cmake {
                // ggml at -O0 is unusably slow, so native code is optimized in every variant.
                arguments += listOf(
                    "-DCMAKE_BUILD_TYPE=Release",
                    "-DANDROID_STL=c++_shared",
                    "-DVOXNEXUS_MT_DIR=${engineDir.absolutePath}",
                )
                targets += listOf("voxnexus_mt_jni", "voxnexus_asr_jni") + ggmlCpuVariants.map { "ggml-cpu-$it" }
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.31.6"
        }
    }

    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = rootProject.file(releaseKeystore)
                storePassword = signing("storePassword", "VNMT_KEYSTORE_PASSWORD")
                keyAlias = signing("keyAlias", "VNMT_KEY_ALIAS")
                keyPassword = signing("keyPassword", "VNMT_KEY_PASSWORD")
                // APK Signature Scheme v3, which every supported Android version (9 and later) verifies and which
                // allows rotating the key later; with minSdk 28 apksigner then leaves out v2
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        release {
            // Line tables in the native libraries kept under build/intermediates/merged_native_libs, for
            // symbolizing crashes with ndk-stack; the APK gets stripped copies, and the code is the same.
            externalNativeBuild {
                cmake {
                    cFlags += "-gline-tables-only"
                    cppFlags += "-gline-tables-only"
                }
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // The ggml CPU variants are dlopen()ed from nativeLibraryDir, so the libraries must be extracted.
    packaging {
        jniLibs { useLegacyPackaging = true }
    }

    // A bundled model is copied out of the APK once; deflate would only slow that down.
    androidResources { noCompress += "gguf" }

    testOptions {
        unitTests.isReturnDefaultValues = true
        // Robolectric renders the Compose screens on the JVM with the app's resources and assets. Its text layout
        // keeps native objects for the life of the JVM, more than the default 512 MB hold for all screen tests.
        unitTests.isIncludeAndroidResources = true
        unitTests.all { it.maxHeapSize = "2g" }
    }
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

abstract class PrepareModelAsset : DefaultTask() {
    @get:Optional
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val model: RegularFileProperty

    /**
     * LICENSE, NOTICE and GEMMA_TERMS next to the model, as `hf download` of the model repository leaves them. The
     * VoxNexus MT Community License 1.0 (section 5.1) has every distribution of the model carry a copy of the
     * license, of the Gemma Terms of Use and the unmodified NOTICE; the build fails without them.
     */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val terms: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun run() {
        val out = outputDir.get().asFile
        out.deleteRecursively()
        out.mkdirs()
        val src = model.orNull?.asFile
        if (src == null) {
            logger.warn("voxnexusMt.model is not set: the APK has no bundled model, users import one on first launch")
            return
        }
        val missing = terms.files.filter { !it.isFile }.map { it.name }
        if (missing.isNotEmpty()) {
            throw GradleException(
                "voxnexusMt.model: ${missing.joinToString()} not found next to ${src.name}. Download the whole model " +
                    "repository, e.g. `hf download voxnexusai/VoxNexus-MT-0.6B-GGUF --local-dir <dir>`: its license " +
                    "files must ship with the model (see the README, Model)."
            )
        }
        val dir = File(out, "models").apply { mkdirs() }
        val dst = File(dir, "voxnexus-mt.gguf")
        val md = MessageDigest.getInstance("SHA-256")
        src.inputStream().use { input ->
            dst.outputStream().use { output ->
                val buf = ByteArray(1 shl 20)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    md.update(buf, 0, n)
                    output.write(buf, 0, n)
                }
            }
        }
        val sha = md.digest().joinToString("") { "%02x".format(it) }
        val manifest = mapOf("file" to dst.name, "name" to src.name, "size" to src.length(), "sha256" to sha)
        File(dir, "model.json").writeText(JsonOutput.toJson(manifest) + "\n")
        // copied unchanged; the NOTICE also holds the notice the Gemma Terms of Use (section 3.1) require
        terms.files.forEach { it.copyTo(File(dir, it.name)) }
    }
}

/**
 * Unpacks the speech model zips in [models] (VoxNexus-ASR-<language>-mnn.zip, as downloaded from the model repositories)
 * to assets/asr/<language>/: the files the app uses, the zip's LICENSE and NOTICE (VoxNexus ASR Community License 1.0,
 * section 4.1), and asr.json with each file's size and SHA-256 for the copy the app makes on first use.
 */
abstract class PrepareAsrAssets : DefaultTask() {
    @get:Optional
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val models: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun run() {
        val out = outputDir.get().asFile
        out.deleteRecursively()
        out.mkdirs()
        val files = listOf("encoder.mnn", "decoder.mnn", "joiner.mnn", "tokens.txt", "LICENSE", "NOTICE")
        for (zip in models.files.filter { it.isFile }) {
            val language = Regex("VoxNexus-ASR-(zh|en)-mnn\\.zip").matchEntire(zip.name)?.groupValues?.get(1) ?: continue
            val dir = File(out, "asr/$language").apply { mkdirs() }
            val manifest = linkedMapOf<String, Any>()
            ZipFile(zip).use { z ->
                for (name in files) {
                    val entry = z.entries().asSequence()
                        .firstOrNull { !it.isDirectory && it.name.substringAfterLast('/') == name && "offline" !in it.name }
                        ?: throw GradleException("voxnexusMt.asrModels: ${zip.name} has no $name")
                    val md = MessageDigest.getInstance("SHA-256")
                    val target = File(dir, name)
                    z.getInputStream(entry).use { input ->
                        target.outputStream().use { output ->
                            val buf = ByteArray(1 shl 16)
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                md.update(buf, 0, n)
                                output.write(buf, 0, n)
                            }
                        }
                    }
                    manifest[name] = mapOf("size" to target.length(), "sha256" to md.digest().joinToString("") { "%02x".format(it) })
                }
            }
            File(dir, "asr.json").writeText(JsonOutput.toJson(mapOf("name" to zip.name, "files" to manifest)) + "\n")
        }
        if (models.files.none { it.isFile && it.name.matches(Regex("VoxNexus-ASR-(zh|en)-mnn\\.zip")) }) {
            logger.info("voxnexusMt.asrModels is not set: no speech model in the APK")
        }
    }
}

/** Bundles the license texts shown on the Open-source licenses page (assets/licenses/). */
abstract class PrepareLicenses : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val appLicense: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val engineLicense: RegularFileProperty

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val texts: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun run() {
        val dir = File(outputDir.get().asFile, "licenses")
        dir.deleteRecursively()
        dir.mkdirs()
        appLicense.get().asFile.copyTo(File(dir, "voxnexus-mt-android.txt"))
        engineLicense.get().asFile.copyTo(File(dir, "voxnexus-mt-cpp.txt"))
        texts.files.forEach { it.copyTo(File(dir, it.name)) }
    }
}

val prepareLicenses = tasks.register<PrepareLicenses>("prepareLicenses") {
    appLicense.set(rootProject.file("LICENSE"))
    engineLicense.set(File(engineDir, "LICENSE"))
    texts.from(rootProject.fileTree("licenses") { include("*.txt") })
    outputDir.set(layout.buildDirectory.dir("generated/vnmt-licenses"))
}

val prepareAsrAssets = tasks.register<PrepareAsrAssets>("prepareAsrAssets") {
    bundledAsrModels?.let { d -> models.from(listOf("zh", "en").map { File(d, "VoxNexus-ASR-$it-mnn.zip") }) }
    outputDir.set(layout.buildDirectory.dir("generated/vnmt-asr"))
}

val prepareModelAsset = tasks.register<PrepareModelAsset>("prepareModelAsset") {
    bundledModel?.let { m ->
        model.set(m)
        terms.from(listOf("LICENSE", "NOTICE", "GEMMA_TERMS").map { File(m.parentFile, it) })
    }
    outputDir.set(layout.buildDirectory.dir("generated/vnmt-model"))
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(prepareModelAsset, PrepareModelAsset::outputDir)
        variant.sources.assets?.addGeneratedSourceDirectory(prepareAsrAssets, PrepareAsrAssets::outputDir)
        variant.sources.assets?.addGeneratedSourceDirectory(prepareLicenses, PrepareLicenses::outputDir)
        // libMNN.so and libsherpa-mnn-c-api.so, which CMake links but does not package
        variant.sources.jniLibs?.addStaticSourceDirectory(File(sherpaMnnDir, "jniLibs").path)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.core)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
}

// The Maven modules in the release APK, one group:name:version per line, for the SBOM and the license
// check (tools/release/sbom.py).
val releaseDependencies = tasks.register("releaseDependencies") {
    description = "Writes the resolved release runtime dependencies to build/outputs/sbom/release-dependencies.txt"
    val ids = configurations.named("releaseRuntimeClasspath").map { conf ->
        conf.incoming.resolutionResult.allComponents
            .mapNotNull { (it.id as? org.gradle.api.artifacts.component.ModuleComponentIdentifier)?.displayName }
            .sorted()
    }
    val out = layout.buildDirectory.file("outputs/sbom/release-dependencies.txt")
    inputs.property("ids", ids)
    outputs.file(out)
    doLast { out.get().asFile.writeText(ids.get().joinToString("\n", postfix = "\n")) }
}
