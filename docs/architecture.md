# Architecture

```
 Compose UI (ui/screens)            TranslateViewModel                EngineRepository (one per process)
 Home, language picker,   <---->   UI state, language pair,   ---->  ModelStore: find / copy / import the GGUF
 About, licenses                    debug test hook                   NativeBackend.open(): load the model
                                          |                                     |
                                          v                                     v
                                     Translator  ---- TranslationBackend ---- NativeBackend ---- JNI (voxnexus_mt_jni.cpp)
                                     lines, sentences,                                              |
                                     cancel, totals                                     voxnexus-mt C API (submodule)
                                                                                        llama.cpp + ggml CPU backends
```

## Native build

`app/src/main/cpp/CMakeLists.txt` adds the voxnexus-mt.cpp tree (git submodule `third_party/voxnexus-mt.cpp`) with
the Android recipe of its README: shared libraries, `GGML_BACKEND_DL` with `GGML_CPU_ALL_VARIANTS`, no OpenMP. Each
CPU variant (`libggml-cpu-android_armv8.0_1.so` ... `armv9.2_2`) is a separate library and the best one for the phone
is loaded at run time. `tools/voxnexus-mt` is added directly because `LLAMA_BUILD_TOOLS` is off. Every library is
linked for 16 KB pages.

Gradle builds the `voxnexus_mt_jni` target and the seven CPU variants (the `targets` list in `app/build.gradle.kts`;
a library missing from that list is not packaged). Native code is always compiled as Release, debug builds included:
ggml at -O0 is too slow to use. Native libraries are extracted at install time (`useLegacyPackaging`) because the CPU
variants are opened with `dlopen` from `nativeLibraryDir`.

## JNI bridge

`app/src/main/cpp/voxnexus_mt_jni.cpp` and `engine/NativeBridge.kt`:

- `ggml_backend_load_all_from_path(nativeLibraryDir)` runs once before the first `voxnexus_mt_init`; ggml's default
  search looks next to `/system/bin/app_process64` and would find nothing.
- Classes and methods called from C++ are resolved once in `JNI_OnLoad`; `app/proguard-rules.pro` keeps them from R8.
- Strings cross as real UTF-8 byte arrays, not `NewStringUTF` (modified UTF-8 breaks characters outside the BMP).
- `voxnexus_mt_last_error()` is thread-local, so it is read on the thread of the failing call.
- C++ exceptions are caught at the boundary and rethrown as `VoxNexusMtException`.
- The engine logs to stderr only; `JNI_OnLoad` pipes stderr into logcat (tag `voxnexus-mt`).

## Translation

`engine/Translator.kt` runs every engine call on one thread (`Translator.ENGINE`). The model was trained on single
lines and reads at most 512 tokens, so:

- every line of the input is translated on its own and the line breaks are kept;
- a line the engine rejects as too long is split into sentences (`engine/Segmenter.kt`, `BreakIterator`), and a
  sentence that is still too long into pieces at spaces; the pieces are joined with a space, or without one for
  Chinese, Japanese, Thai, Lao, Khmer and Burmese;
- if a piece fails, the text translated so far is kept and the error is shown below it.

Cancellation: `voxnexus_mt_translate_stream` resets the engine's cancel flag at the start of each call, so `cancel()`
also sets a per-call flag that the streaming callback checks; the callback returning false stops the engine.

`Translator` talks to a `TranslationBackend`, so its logic is unit-tested with a fake engine on the JVM
(`app/src/test`).

## Models

`model/ModelStore.kt` looks for a model in this order:

1. debug builds only: `model.gguf` pushed to the app's external files directory;
2. a model imported with the system file picker (checked for the GGUF magic, copied to private storage);
3. the model bundled in the APK (`assets/models/`, written by the `prepareModelAsset` Gradle task together with its
   size and SHA-256 and with the LICENSE, NOTICE and GEMMA_TERMS of the model repository, which the licenses page
   lists), copied once to private storage because the engine maps files by path.

Copies go through a temporary file after a free-space check and are verified before use. With no model the home
screen offers the import.

## UI

Compose without a navigation library (`MainActivity.Screen`). The home screen shares its height between the input
and result cards; below 560 dp (landscape, keyboard open on small phones) the page scrolls instead, and the title is
hidden when the keyboard is open or the screen is short. Test tags become uiautomator resource IDs
(`testTagsAsResourceId`); `tools/cloud/run_device.py` taps `vnmt.*` tags.

Design tokens are in `ui/theme/VoxTheme.kt`: a bright Song-dynasty palette (rice paper, ink, the malachite and azurite
of "A Thousand Li of Rivers and Mountains", cinnabar), small radii and hairlines. Titles use
`res/font/song_serif.otf`, a subset of Noto Serif CJK that only holds the characters of the UI strings
(`tools/brand/make_brand.py`); user text and translations use the system fonts. The logo (two pages, wen and A, with
an arrow rising from the fold) and the launcher icons are generated by the same script.

## Debug test hook

Debug builds accept `am start -n ai.voxnexus.mt.demo/.MainActivity --es vnmt.cases <file>`, where `<file>` is a TSV
in the app's external files directory (`id`, `source`, `target`, `text` with `\n` for line breaks, optional
`cancel_after_ms`). Each case runs through the same path as the Translate button and is logged as
`VNMT_RESULT {json}`, followed by `VNMT_DONE`; model loading logs `VNMT_READY {json}`.
