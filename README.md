# VoxNexus MT for Android

An offline translation app for [voxnexus-mt.cpp](https://github.com/VoxNexusAI/voxnexus-mt.cpp): type or paste
text, pick two of the model's languages, and the translation streams in on the phone. The app has no network
permission; nothing you type leaves the device. Every result shows the engine's timings (encode, first token,
decode speed).

**Model:** the APK does not contain the voxnexus-mt model. Download a GGUF file from
[cybernexusai/VoxNexus-MT-0.6B-GGUF](https://huggingface.co/cybernexusai/VoxNexus-MT-0.6B-GGUF)
and import it in the app (see [Model](#model)). The original weights are in
[cybernexusai/VoxNexus-MT-0.6B](https://huggingface.co/cybernexusai/VoxNexus-MT-0.6B).

<p>
  <img src="docs/screenshots/home-light.png" width="23%" alt="Home, light theme">
  <img src="docs/screenshots/home-dark.png" width="23%" alt="Home, dark theme">
  <img src="docs/screenshots/languages.png" width="23%" alt="Language picker">
  <img src="docs/screenshots/about.png" width="23%" alt="About page, dark theme">
</p>

- Kotlin and Jetpack Compose, one activity; arm64-v8a phones with Android 9 (API 28) or later.
- The engine is built from source by Gradle, with every ggml CPU variant for arm64; the best one for the phone is
  picked at run time.
- The model is bundled in the APK at build time, or imported in the app with the system file picker.
- Bright Song-dynasty styling (rice paper, malachite and azurite, a Song serif for titles), light by default with a
  dark theme one tap away; English, Simplified Chinese and Traditional Chinese user interface.

## Status

Version 0.1.0 is a demo. Signed APKs without a model, with an SBOM and checksums, are on the
[Releases](https://github.com/VoxNexusAI/voxnexus-mt-android/releases) page; they start on an import screen, where
you pick the model file you downloaded (see [Model](#model)).

## Build

Requirements:

- JDK 17 to 27 (Gradle 9.9, Android Gradle plugin 9.5), Android SDK command-line tools, and these SDK packages:

  ```sh
  sdkmanager "platforms;android-37.1" "build-tools;36.0.0" "cmake;3.31.6" "ndk;29.0.14206865"
  ```

- About 2 GB of disk for the build; the native code takes a few minutes on the first build.

```sh
git clone --recurse-submodules --shallow-submodules https://github.com/VoxNexusAI/voxnexus-mt-android.git
cd voxnexus-mt-android
echo "sdk.dir=/path/to/android-sdk" > local.properties
echo "voxnexusMt.model=/path/to/model.gguf" >> local.properties   # optional, see Model
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Settings, in `local.properties` or as `-P` flags (relative paths are resolved against the repository root):

| name | meaning |
| --- | --- |
| `voxnexusMt.model` | GGUF to bundle into the APK. Without it the app asks for a model on first launch. `-PvoxnexusMt.model=` builds without a model even when `local.properties` sets one. |
| `voxnexusMt.dir` | voxnexus-mt.cpp source tree, default `third_party/voxnexus-mt.cpp`. |

Release builds (`./gradlew :app:assembleRelease`) are shrunk with R8 and signed with the key described in
`keystore.properties` at the repository root (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`) or in the
environment (`VNMT_KEYSTORE_FILE`, `VNMT_KEYSTORE_PASSWORD`, `VNMT_KEY_ALIAS`, `VNMT_KEY_PASSWORD`). Without either the
APK is left unsigned. Neither file is ever committed.

The version comes from the latest `vX.Y.Z` git tag: `versionName` is `git describe` without the `v` (`0.2.0`, or
`0.2.0-3-gabc1234` three commits later), `versionCode` is `X * 10000 + Y * 100 + Z`. Without a tag it is `0.1.0-dev`.

### Device requirements

- arm64 (`arm64-v8a`) phone; standard x86_64 emulator images cannot run the engine.
- Storage: the APK with a bundled model is about 400 MB, and the first launch copies the model (346 MB) to private
  storage, so about 800 MB in total. Without a bundled model the APK is about 8 MB plus the imported model.
- Memory: about 700 MB while a model is loaded.

## Model

| repository | contents | for |
| --- | --- | --- |
| [cybernexusai/VoxNexus-MT-0.6B-GGUF](https://huggingface.co/cybernexusai/VoxNexus-MT-0.6B-GGUF) | GGUF files for voxnexus-mt.cpp | the app: download one file and import it |
| [cybernexusai/VoxNexus-MT-0.6B](https://huggingface.co/cybernexusai/VoxNexus-MT-0.6B) | original weights (Hugging Face format) | converting or quantizing yourself |

### Try the app

1. Install the APK from the [Releases](https://github.com/VoxNexusAI/voxnexus-mt-android/releases) page.
2. On the phone, open [VoxNexus-MT-0.6B-GGUF](https://huggingface.co/cybernexusai/VoxNexus-MT-0.6B-GGUF), go to
   "Files and versions" and download one `.gguf` file. The app is tested with the Q4_0 quantization (about 350 MB);
   a loaded model takes about 700 MB of memory.
3. Open the app, tap Import model and pick the downloaded file. The app checks the file and copies it into its
   private storage, so the import needs the file's size in free space once more; after that the download can be
   deleted.

To switch models later use About > Import another model. The app itself never downloads anything: it has no network
permission.

### Bundle the model in your own build

```sh
hf download cybernexusai/VoxNexus-MT-0.6B-GGUF --local-dir VoxNexus-MT-0.6B-GGUF   # pip install huggingface_hub
echo "voxnexusMt.model=VoxNexus-MT-0.6B-GGUF/<file>.gguf" >> local.properties
./gradlew :app:assembleDebug
```

The APK then contains the model (about 400 MB) and starts translating without an import. Debug builds also load a
file pushed to `/sdcard/Android/data/ai.voxnexus.mt.demo/files/model.gguf`, which is handy during development.

### Convert the original weights

Only needed for another quantization. Python requirements are in
`third_party/voxnexus-mt.cpp/requirements/requirements-convert_hf_to_gguf.txt`; build `llama-quantize` from the
engine tree with CMake.

```sh
hf download cybernexusai/VoxNexus-MT-0.6B --local-dir VoxNexus-MT-0.6B
python third_party/voxnexus-mt.cpp/convert_hf_to_gguf.py VoxNexus-MT-0.6B --outtype f32 \
    --model-name voxnexus-mt --outfile voxnexus-mt-F32.gguf
llama-quantize --pure voxnexus-mt-F32.gguf voxnexus-mt-Q4_0.gguf Q4_0
```

Convert with the engine's `convert_hf_to_gguf.py`: GGUF files that still use Hugging Face tensor names are rejected
by the engine.

The model weights are derived from Gemma and are provided under and subject to the
[Gemma Terms of Use](https://ai.google.dev/gemma/terms); their use must follow the
[Gemma Prohibited Use Policy](https://ai.google.dev/gemma/prohibited_use_policy).

## Privacy

The app has no network permission, collects no data and does not write your texts or translations to storage. The
details are in [PRIVACY.md](PRIVACY.md); the app shows a summary under About > Privacy.

## Limitations

- The model translates one line at a time and reads at most 512 tokens per call. Longer lines are split into
  sentences, which loses some context between them.
- Plain text only; formatting is not kept.
- The user interface is in English, Simplified Chinese and Traditional Chinese.

## Troubleshooting

- "No model": the APK was built without `voxnexusMt.model`; import a GGUF from
  [VoxNexus-MT-0.6B-GGUF](https://huggingface.co/cybernexusai/VoxNexus-MT-0.6B-GGUF) or rebuild with one.
- "The engine does not support this model": the file is not a voxnexus-mt GGUF, or it uses Hugging Face tensor
  names; use a file from VoxNexus-MT-0.6B-GGUF or convert again as above.
- "Not enough storage": free the space shown in the message; the model is copied once into the app.
- Logs: `adb logcat -s VNMT:* voxnexus-mt:*` shows the model load (`VNMT_READY`) and engine messages.
- Native crashes: release builds keep the unstripped libraries, with line tables, in
  `app/build/intermediates/merged_native_libs/release/` (CI uploads them as `native-symbols`). Symbolize a crash with
  `adb logcat -d | $NDK/ndk-stack -sym <that directory>/mergeReleaseNativeLibs/out/lib/arm64-v8a`.

## Development

- [docs/architecture.md](docs/architecture.md): how the app, the JNI bridge and the engine fit together.
- Tests: `./gradlew :app:testDebugUnitTest` runs on the JVM, no phone: the translation logic with a fake engine, and
  the screens with Robolectric. On a phone, `tools/cloud/run_device.py` installs a debug
  build, runs the sentences of `tools/cloud/cases.tsv` and takes screenshots; it works with a phone on USB
  (`--serial`) or a Google Cloud Device Streaming phone (`--device`, needs a service-account key and
  `tools/cloud/requirements.txt`).
- `tools/brand/make_brand.py` regenerates the title font subset and the logo; run it after editing UI strings.
- CI (`.github/workflows/ci.yml`) runs on pull requests and on demand. Until voxnexus-mt.cpp is published (planned
  for January 2027) it needs a repository secret `SUBMODULE_TOKEN`: a fine-grained token with read access to that
  repository.

Contributions are welcome, see [CONTRIBUTING.md](CONTRIBUTING.md). Report security issues privately as described in
[SECURITY.md](SECURITY.md).

## License

The app is released under the MIT License ([LICENSE](LICENSE)). Third-party components and their licenses are listed
in [NOTICE](NOTICE) and in the app under About > Open-source licenses; each release has an SBOM (CycloneDX) with every
component, its version and its license, and CI checks them with `tools/release/sbom.py`. No model file is part of
this repository.
