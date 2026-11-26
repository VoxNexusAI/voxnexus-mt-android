# Changelog

## 0.1.0 - 2026-11-26

First version of the demo app.

- Offline text translation between the languages of the loaded voxnexus-mt model (33 for the current model),
  with streaming output, Stop, copy and paste, and the engine's timings under every result.
- Long inputs: every line is translated on its own; a line the model cannot read at once is split into sentences.
- Model sources: bundled in the APK at build time, or imported with the system file picker.
- Bright Song-dynasty styling, light by default with a dark theme one tap away; English, Simplified Chinese and
  Traditional Chinese user interface, also selectable per app on Android 13 and later.
- About page with engine, model and CPU backend details, the model terms, and the open-source licenses.
- Engine: voxnexus-mt.cpp 0.1.0 (submodule commit b33ed01d6), all ggml CPU variants for arm64, 16 KB pages.
