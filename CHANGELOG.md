# Changelog

## Unreleased

- Engine: voxnexus-mt.cpp 0.1.3 (was 0.1.0, submodule commit b33ed01d6). After the padded copy of the output
  embedding is made, its mapped pages are released: on a Galaxy S24, Galaxy A34 and moto g05 the app needs about
  135 MiB less memory once the model is loaded (PSS 507 - 527 MiB instead of 642 - 663 MiB). On phones with DotProd
  and without i8mm (Cortex-A75, Cortex-A78) the decoder steps use a faster kernel: the 14 test sentences took 7%
  less time on the moto g05; the A34 and the S24 (i8mm) ran as fast as before. The ARMv8.0 CPU variant uses the
  repacked Q4_0 layout too. The kernels give the same results bit for bit, but the repetition penalty is now off
  by default (1.0 instead of 1.05), as in the published quality scores: 2 of the 14 test translations change
  slightly (two long English to Chinese texts).
- Speech input in Chinese (Simplified) and English: press and hold the speak button, speak, release, and the
  recognized text is translated. The text shows up while you speak; pauses split a long hold into sentences; a
  press under half a second does nothing and a hold ends after 60 seconds. Speech is recognized on the phone with
  the open-source VoxNexus ASR models (VoxNexus-ASR-zh-28M-v1, VoxNexus-ASR-en-24M-v1) and the prebuilt
  VoxNexus-sherpa-mnn runtime v0.1.1. There is no language identification.
- For other source languages, Traditional Chinese included, the speak button explains that speech input in those
  languages comes with the VoxHub SDK and opens its application page (www.voxnexus.ai/app/voxedge) in the browser.
- Speech models are imported from the model zip (About > Import a speech model, or from the speak button), bundled
  at build time (`voxnexusMt.asrModels`) or, in debug builds, pushed with adb; their LICENSE and NOTICE are shown
  under Open-source licenses. Release APKs never bundle one.
- The app asks for the microphone permission on the first hold; it is the only permission besides none for the
  network. PRIVACY.md and About > Privacy say how the audio is handled.
- Home screen: the speak button takes the bottom of the screen, the Translate button moves into the text card, and
  the language picker marks the languages with speech input.
- The model is published on Hugging Face:
  [VoxNexus-MT-0.6B-GGUF](https://huggingface.co/voxnexusai/VoxNexus-MT-0.6B-GGUF) with the GGUF files
  for the app and [VoxNexus-MT-0.6B](https://huggingface.co/voxnexusai/VoxNexus-MT-0.6B) with the original
  weights. The README and the release notes say where to download it and how to import it.
- The model's license is the VoxNexus MT Community License 1.0, together with the Gemma Terms of Use: About > Model
  terms, the README and NOTICE say so, and the Gemma notice and policy now point to gemma.ai.
- The import screen links to the model's Hugging Face page.
- A model bundled at build time needs the LICENSE, NOTICE and GEMMA_TERMS of the model repository next to it; the
  build copies them into the APK, where About > Open-source licenses shows them, and stops without them.
- Build: Gradle 9.9.2, Android Gradle plugin 9.5.3 (Kotlin built in), Compose BOM 2026.11.01 (Compose 1.13,
  Material 3 1.5) and compileSdk 37.1; targetSdk stays 36. The release APK has 67 Maven modules instead of 74, all
  Apache-2.0.

## 0.1.0 - 2026-11-26

First version of the demo app.

- Offline text translation between the languages of the loaded voxnexus-mt model (33 for the current model),
  with streaming output, Stop, copy and paste, and the engine's timings under every result.
- Long inputs: every line is translated on its own; a line the model cannot read at once is split into sentences.
- Model sources: bundled in the APK at build time, or imported with the system file picker.
- Bright Song-dynasty styling, light by default with a dark theme one tap away; English, Simplified Chinese and
  Traditional Chinese user interface, also selectable per app on Android 13 and later.
- About page with engine, model and CPU backend details, the privacy statement, the model terms, and the
  open-source licenses, including the code that ggml and llama.cpp take from YaRN, ggllm.cpp, FP16, Arm Optimized
  Routines and OpenVINO.
- Privacy statement (PRIVACY.md): no network access, no data collection, nothing written to storage but the settings
  and the model.
- Release files: a signed APK without a model, an SBOM (CycloneDX) of every component with its license, the native
  symbols and the R8 mapping, and checksums (tools/release/make_release.py). CI checks the license of every component
  in the APK (tools/release/sbom.py).
- Engine: voxnexus-mt.cpp 0.1.0 (submodule commit b33ed01d6), all ggml CPU variants for arm64, 16 KB pages.
