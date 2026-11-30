# Changelog

## Unreleased

- The model is published on Hugging Face:
  [VoxNexus-MT-0.6B-GGUF](https://huggingface.co/cybernexusai/VoxNexus-MT-0.6B-GGUF) with the GGUF files
  for the app and [VoxNexus-MT-0.6B](https://huggingface.co/cybernexusai/VoxNexus-MT-0.6B) with the original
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
