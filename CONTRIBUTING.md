# Contributing

## What this repository is

VoxNexus MT for Android is the demo app of [voxnexus-mt.cpp](https://github.com/VoxNexusAI/voxnexus-mt.cpp), the
on-device inference engine of the voxnexus-mt translation model. The app is Kotlin and Jetpack Compose with a small
JNI bridge; the engine is a git submodule in `third_party/voxnexus-mt.cpp` and is built from source by Gradle.
[docs/architecture.md](docs/architecture.md) explains how the pieces fit together.

## Which changes are welcome

- fixes for crashes, wrong behavior and layout problems on real phones
- accessibility, translations of the user interface, and support for more screen sizes
- performance and memory work in the app and in the JNI bridge
- tests (JVM unit tests run without a phone, see below) and documentation

Changes to the engine itself (the library, model support, conversion, speed of inference) belong in
voxnexus-mt.cpp; this repository only moves the submodule to a new engine commit.

For a large change or a new feature, open an issue first.

## Developer Certificate of Origin

Every commit must be signed off under the [Developer Certificate of Origin](https://developercertificate.org/)
(DCO). The sign-off certifies that you wrote the change or otherwise have the right to submit it under the license
of this repository. Add it with:

```sh
git commit -s
```

This adds a line `Signed-off-by: Your Name <your email>` to the commit message. To add a missing sign-off to the
commits of your branch: `git rebase --signoff main`.

## AI-assisted contributions

AI-assisted contributions are allowed, with two conditions:

- Disclose in the pull request how AI was used (the pull request template has a field for this). Trivial
  autocomplete needs no disclosure.
- You must understand every line you submit and be able to explain it to a reviewer without AI help. You are
  responsible for the change, however it was produced.

## Coding style

- Kotlin: the official Kotlin style (`kotlin.code.style=official`), 4 spaces, no wildcard imports. Keep logic that
  can be tested without Android out of composables (see `ui/LanguagePair.kt`, `ui/Stats.kt`, `engine/Translator.kt`).
- C++ (JNI): the style of voxnexus-mt.cpp / llama.cpp: 4 spaces, `snake_case`, `void * ptr`, short comments.
- Python (`tools/`): must pass `flake8` with the repository's `.flake8`.
- ASCII only in code and docs (`-` not an em-dash, `->` not an arrow). Exceptions: translated strings in
  `app/src/main/res/values-*/` and the test sentences in `tools/cloud/cases.tsv`. Write other characters in the
  English strings as `\uXXXX`.
- Colors, sizes and type come from `ui/theme/VoxTheme.kt`; do not add Material colors or literal sizes to screens.
- Every user-visible string goes into `strings.xml`, with its Chinese versions in `values-zh/strings.xml`
  (Simplified) and `values-b+zh+Hant/strings.xml` (Traditional). A new UI language also goes into
  `res/xml/locales_config.xml`.

### Strings, the title font and the logo

Titles use `res/font/song_serif.otf`, a subset of Noto Serif CJK that only contains the characters of the UI
strings. After adding or changing strings, regenerate it (CI fails otherwise). The same script draws the logo and
the launcher icons, whose two letters come from Noto Serif CJK Bold:

```sh
python -m venv .venv && .venv/bin/pip install -r tools/brand/requirements.txt
.venv/bin/python tools/brand/make_brand.py --res app/src/main/res \
    --serif /path/to/NotoSerifCJK-Regular.ttc#2 --bold /path/to/NotoSerifCJK-Bold.ttc#2
```

On Debian and Ubuntu both fonts are in the `fonts-noto-cjk` package
(`/usr/share/fonts/opentype/noto/NotoSerifCJK-Regular.ttc` and `NotoSerifCJK-Bold.ttc`; index 2 is the SC face).

## Tests to run before a pull request

```sh
./gradlew :app:assembleDebug :app:lintDebug :app:testDebugUnitTest
```

The unit tests run on the JVM: the translation logic with a fake engine, and the screens with Robolectric
(`app/src/test/.../ui/screens/ScreensTest.kt`). For changes that touch the engine bridge, translation or layout,
also run the app on a phone. `tools/cloud/run_device.py --serial <adb serial>` installs a debug build on a phone
connected over USB, runs the test sentences of `tools/cloud/cases.tsv`, and saves results and screenshots in light,
dark, landscape and with the keyboard open. Attach screenshots of UI changes to the pull request.

The app only runs on arm64 phones (`arm64-v8a`); the usual x86_64 emulator images cannot load the engine.

## Releases

Maintainers tag releases as `vX.Y.Z` on main; the app version is derived from the tag (see the README), so there
is no version number to edit. Give the top section of CHANGELOG.md its version and date first.
