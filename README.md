# VoxNexus MT for Android

An offline translation app for [voxnexus-mt.cpp](https://github.com/VoxNexusAI/voxnexus-mt.cpp): type or paste
text, or hold the speak button and say it in Chinese or English; pick two of the model's 33 languages and script
variants (it translates directly between any pair, 1,056 directions), and the translation streams in on the phone.
The app has no network permission; nothing you type or say leaves the device. Every result shows the engine's
timings (encode, first token, decode speed).

**Model:** the APK does not contain the model. Download `VoxNexus-MT-0.6B-Q4_0.gguf` from
[voxnexusai/VoxNexus-MT-0.6B-GGUF](https://huggingface.co/voxnexusai/VoxNexus-MT-0.6B-GGUF) (sign in and accept
the license on that page first) and import it in the app, see [Model](#model). The model has its own license, the
VoxNexus MT Community License 1.0, and is also subject to the Gemma Terms of Use.

**Speech input** uses the open-source VoxNexus ASR models, one for Mandarin Chinese and one for English; import the
model of a language once, see [Speech input](#speech-input). For speech in other languages there is the VoxHub SDK
(apply at www.voxnexus.ai/app/voxedge).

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
- Speech input in Chinese (Simplified) and English: press and hold to speak, release to translate. Speech is
  recognized on the phone by [VoxNexus-sherpa-mnn](https://github.com/VoxNexusAI/VoxNexus-sherpa-mnn), linked as its
  prebuilt release, pinned by SHA-256.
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
python3 tools/asr/fetch_sherpa_mnn.py      # the speech recognition runtime (prebuilt, 8 MB download)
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
| `voxnexusMt.asrModels` | Directory with `VoxNexus-ASR-zh-mnn.zip` and/or `VoxNexus-ASR-en-mnn.zip`, the speech models to bundle. Without it the app asks for a speech model on the first hold. |

Release builds (`./gradlew :app:assembleRelease`) are shrunk with R8 and signed with the key described in
`keystore.properties` at the repository root (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`) or in the
environment (`VNMT_KEYSTORE_FILE`, `VNMT_KEYSTORE_PASSWORD`, `VNMT_KEY_ALIAS`, `VNMT_KEY_PASSWORD`). Without either the
APK is left unsigned. Neither file is ever committed.

The version comes from the latest `vX.Y.Z` git tag: `versionName` is `git describe` without the `v` (`0.2.0`, or
`0.2.0-3-gabc1234` three commits later), `versionCode` is `X * 10000 + Y * 100 + Z`. Without a tag it is `0.1.0-dev`.

### Device requirements

- arm64 (`arm64-v8a`) phone; standard x86_64 emulator images cannot run the engine.
- Storage: the APK with a bundled model is about 360 MiB, and the first launch copies the model (346 MiB) to private
  storage, so about 700 MiB in total. Without a bundled model the APK is about 10 MiB plus the imported model
  (346 MiB). A speech model takes another 32.5 MiB (Chinese) or 26.9 MiB (English).
- Memory: about 700 MiB while a model is loaded.

## Model

| repository | contents | for |
| --- | --- | --- |
| [voxnexusai/VoxNexus-MT-0.6B-GGUF](https://huggingface.co/voxnexusai/VoxNexus-MT-0.6B-GGUF) | `VoxNexus-MT-0.6B-Q4_0.gguf` (346 MiB): the Q4_0 model as trained (quantization-aware training), for voxnexus-mt.cpp | the app: download it and import it, or bundle it |
| [voxnexusai/VoxNexus-MT-0.6B](https://huggingface.co/voxnexusai/VoxNexus-MT-0.6B) | BF16 weights in the Hugging Face Transformers format | Transformers; converting to other formats |

Both repositories are gated: sign in to Hugging Face (a free account) and fill in the access form on the model page
("Agree and access"); access is granted right away. Evaluation, research and non-commercial use need no registration;
for commercial use the same form is the registration (see [License of the model](#license-of-the-model)).

### Try the app

1. Install the APK from the [Releases](https://github.com/VoxNexusAI/voxnexus-mt-android/releases) page and open
   the app. Without a model it shows an import screen.
2. Tap the Hugging Face link on that screen, or open
   [VoxNexus-MT-0.6B-GGUF](https://huggingface.co/voxnexusai/VoxNexus-MT-0.6B-GGUF) in the phone's browser. Sign in
   and accept the license.
3. Under "Files and versions", download `VoxNexus-MT-0.6B-Q4_0.gguf` (346 MiB; the file list shows it as 363 MB).
   The browser usually saves it in the Downloads folder.
4. Back in the app, tap Import model and pick the file. The app checks it and copies it into its private storage,
   so the import needs another 346 MiB of free space once; after that the download can be deleted.

Downloading on a computer works as well: copy the file to the phone (`adb push VoxNexus-MT-0.6B-Q4_0.gguf
/sdcard/Download/`, or over USB file transfer) and import it as in step 4. To switch models later use About > Import
another model. The app itself never downloads anything: it has no network permission.

### Bundle the model in your own build

```sh
pip install -U huggingface_hub
hf auth login                  # a read token of the account that accepted the license
hf download voxnexusai/VoxNexus-MT-0.6B-GGUF --local-dir VoxNexus-MT-0.6B-GGUF
(cd VoxNexus-MT-0.6B-GGUF && sha256sum -c SHA256SUMS)   # VoxNexus-MT-0.6B-Q4_0.gguf: OK
echo "voxnexusMt.model=VoxNexus-MT-0.6B-GGUF/VoxNexus-MT-0.6B-Q4_0.gguf" >> local.properties
./gradlew :app:assembleDebug
```

Download the whole repository, not only the GGUF: the build copies its `LICENSE`, `NOTICE` and `GEMMA_TERMS` into
the APK next to the model (`assets/models/`, shown under About > Open-source licenses), because the license requires
them with every copy of the model that is passed on, and it stops when they are missing.

The APK then contains the model (about 360 MiB) and starts translating without an import. Debug builds also load a
file pushed to `/sdcard/Android/data/ai.voxnexus.mt.demo/files/model.gguf`, which is handy during development.

### Convert the original weights

Only needed for another format, for example Q8_0. For Q4_0 use the published GGUF: it is the Q4_0 model as
trained, while quantizing the BF16 weights yourself gives a different Q4_0 model of somewhat lower quality (5 of the
14 test sentences in `tools/cloud/cases.tsv` come out differently, one of them ungrammatical).

Python requirements are in `third_party/voxnexus-mt.cpp/requirements/requirements-convert_hf_to_gguf.txt`; build
`llama-quantize` from the engine tree with CMake.

```sh
hf download voxnexusai/VoxNexus-MT-0.6B --local-dir VoxNexus-MT-0.6B
python third_party/voxnexus-mt.cpp/convert_hf_to_gguf.py VoxNexus-MT-0.6B --outtype f32 --outfile model-F32.gguf
llama-quantize model-F32.gguf model-Q8_0.gguf Q8_0
```

Convert with the engine's `convert_hf_to_gguf.py`: GGUF files that still use Hugging Face tensor names are rejected
by the engine. A converted or quantized file is a Derivative Model under the license: if you pass it on, its name
must contain, but not begin with, "VoxNexus", and its NOTICE must say who changed what (section 5.3).

### License of the model

The model is released under the
[VoxNexus MT Community License 1.0](https://huggingface.co/voxnexusai/VoxNexus-MT-0.6B-GGUF/blob/main/LICENSE). It is
derived from T5Gemma 2, so it is also provided under and subject to the
[Gemma Terms of Use](https://gemma.ai/resources/terms/), and its use must follow the
[Gemma Prohibited Use Policy](https://gemma.ai/resources/prohibited-use/). In short (the license text decides):

- evaluation, research and non-commercial use are free and need no registration;
- commercial use is free for organizations with an annual revenue, including affiliates, of up to USD 1,000,000
  after registration (the access form on Hugging Face, or
  [voxnexus.ai/community-license/register](https://voxnexus.ai/community-license/register)); larger organizations
  need an Enterprise License (partner@voxnexus.ai);
- products that use the model commercially show "Powered by VoxNexus";
- every copy of the model that is passed on, also inside an app, comes with the license, the Gemma Terms of Use and
  the unmodified NOTICE of the model repository.

This holds for apps built from this repository with the model as well; the app's own code is under the MIT License.

## Speech input

Press and hold the speak button at the bottom of the home screen and speak; release it, and the recognized text goes
into the text box and is translated. While you hold, the text appears as it is recognized, and pauses split a long
hold into sentences. A press shorter than half a second does nothing; a hold ends by itself after 60 seconds.

- Languages: speech input works when the source language is Chinese (Simplified) or English. The Chinese model
  recognizes Mandarin, also mixed with English words, and writes simplified characters, so speech input is not
  offered for Chinese (Traditional). There is no language identification: the app recognizes the source language
  you picked.
- Other languages: the button says that the open-source models cover Chinese and English. Speech input in other
  languages is available with the VoxHub SDK; the dialog opens its application page, www.voxnexus.ai/app/voxedge,
  in the browser.
- The microphone permission is asked for on the first hold. The audio is recognized on the phone and never stored.

| repository | file for the app | size |
| --- | --- | --- |
| [voxnexusai/VoxNexus-ASR-zh-28M-v1](https://huggingface.co/voxnexusai/VoxNexus-ASR-zh-28M-v1) | `VoxNexus-ASR-zh-mnn.zip` | 29.5 MiB (32.5 MiB unpacked) |
| [voxnexusai/VoxNexus-ASR-en-24M-v1](https://huggingface.co/voxnexusai/VoxNexus-ASR-en-24M-v1) | `VoxNexus-ASR-en-mnn.zip` | 24.5 MiB (26.9 MiB unpacked) |

Like the translation model, both repositories are gated: sign in to Hugging Face and accept the license on the model
page. Then:

1. Download the zip of the language under "Files and versions", on the phone or on a computer and copy it over.
2. Hold the speak button and tap Import speech model, or use About > Import a speech model, and pick the zip. The
   app takes the model files with the LICENSE and NOTICE of the zip into its private storage and loads the model
   once to check it; the zip can be deleted afterwards.

To bundle speech models in your own build, put the zips in one directory and set `voxnexusMt.asrModels` to it.
Debug builds also load the files of a zip pushed to
`/sdcard/Android/data/ai.voxnexus.mt.demo/files/asr/zh/` (or `asr/en/`). Release builds never bundle a model.

The speech models are released under the VoxNexus ASR Community License 1.0 (the LICENSE file of each model
repository). The LICENSE and NOTICE of the zip stay with every copy of the model, also inside the app, where About >
Open-source licenses shows them.

## Privacy

The app has no network permission, uses the microphone only while you hold the speak button, collects no data and
does not write your texts, your speech or the translations to storage. The details are in [PRIVACY.md](PRIVACY.md);
the app shows a summary under About > Privacy.

## Limitations

- The model translates one line at a time and reads at most 512 tokens per call. Longer lines are split into
  sentences, which loses some context between them.
- Plain text only; formatting is not kept.
- The user interface is in English, Simplified Chinese and Traditional Chinese.
- Speech input covers Chinese (Simplified) and English, without language identification; the text is translated
  after the release, not while you speak.

## Troubleshooting

- "No model": the APK was built without `voxnexusMt.model`; import `VoxNexus-MT-0.6B-Q4_0.gguf` from
  [VoxNexus-MT-0.6B-GGUF](https://huggingface.co/voxnexusai/VoxNexus-MT-0.6B-GGUF) or rebuild with it.
- The download on Hugging Face fails or asks for access: sign in and accept the license on the model page; for
  `hf download`, log in with `hf auth login` (or set `HF_TOKEN`).
- "The model could not be loaded": often a download that was cut off; compare the file with `SHA256SUMS` of the model
  repository (`sha256sum VoxNexus-MT-0.6B-Q4_0.gguf`) and download it again.
- "The engine does not support this model": the file is not a voxnexus-mt GGUF, or it uses Hugging Face tensor
  names; use the file from VoxNexus-MT-0.6B-GGUF or convert again as above.
- The build stops with "LICENSE, NOTICE, GEMMA_TERMS not found next to ...": download the whole model repository,
  see [Bundle the model in your own build](#bundle-the-model-in-your-own-build).
- "Not enough storage": free the space shown in the message; the model is copied once into the app.
- "No speech model yet": import `VoxNexus-ASR-zh-mnn.zip` or `VoxNexus-ASR-en-mnn.zip`, see
  [Speech input](#speech-input). "That file is not a VoxNexus ASR model zip": pick that zip, not another file of the
  repository.
- "Microphone access is off": allow the microphone under Settings > Apps > VoxNexus MT > Permissions (the dialog
  opens that page).
- "No clear speech detected": keep the button pressed while you speak, and speak towards the phone's microphone.
- The build stops with "VoxNexus-sherpa-mnn not found": run `python3 tools/asr/fetch_sherpa_mnn.py`.
- Logs: `adb logcat -s VNMT:* voxnexus-mt:*` shows the model load (`VNMT_READY`) and engine messages.
- Native crashes: release builds keep the unstripped libraries, with line tables, in
  `app/build/intermediates/merged_native_libs/release/` (CI uploads them as `native-symbols`). Symbolize a crash with
  `adb logcat -d | $NDK/ndk-stack -sym <that directory>/mergeReleaseNativeLibs/out/lib/arm64-v8a`.

## Development

- [docs/architecture.md](docs/architecture.md): how the app, the JNI bridge and the engine fit together.
- Tests: `./gradlew :app:testDebugUnitTest` runs on the JVM, no phone: the translation logic with a fake engine, and
  the screens with Robolectric. On a phone, `tools/cloud/run_device.py` installs a debug
  build, runs the sentences of `tools/cloud/cases.tsv` (and, with `--speech file.wav=zh-Hans:en`, WAV files through
  the speech path) and takes screenshots; it works with a phone on USB
  (`--serial`) or a Google Cloud Device Streaming phone (`--device`, needs a service-account key and
  `tools/cloud/requirements.txt`).
- `tools/brand/make_brand.py` regenerates the title font subset and the logo; run it after editing UI strings.
- CI (`.github/workflows/ci.yml`) runs on pushes to `main`, on pull requests and on demand.

Contributions are welcome, see [CONTRIBUTING.md](CONTRIBUTING.md). Report security issues privately as described in
[SECURITY.md](SECURITY.md).

## License

The app is released under the MIT License ([LICENSE](LICENSE)). Third-party components and their licenses are listed
in [NOTICE](NOTICE) and in the app under About > Open-source licenses; each release has an SBOM (CycloneDX) with every
component, its version and its license, and CI checks them with `tools/release/sbom.py`. No model file is part of
this repository; the models have their own licenses, see [License of the model](#license-of-the-model) and
[Speech input](#speech-input).
