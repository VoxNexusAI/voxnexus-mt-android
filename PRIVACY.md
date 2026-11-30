# Privacy

VoxNexus MT for Android translates on the phone. This statement covers the APKs built from this repository and
published on its Releases page. The short version, also shown in the app under About > Privacy:

> Everything stays on this phone. The app has no network access, collects no data and does not write your texts or
> translations to storage. Your settings and an imported model are kept in the app's private storage, are not backed
> up, and are deleted when you uninstall the app.

## No network, no data collection

- The app requests no permissions. In particular it has no `INTERNET` permission, so Android does not let it open
  network connections. (The manifest lists one permission that AndroidX defines for the app's own internal
  broadcasts; it grants nothing.) The links in the app, to the model's download page and to license texts, open in
  your browser.
- There are no accounts, ads, analytics, crash reporting or other third-party services in the app. The only
  libraries are Android Jetpack, Kotlin and the voxnexus-mt.cpp engine; the full list is in the SBOM attached to each
  release and under About > Open-source licenses.
- Translation runs entirely on the phone's CPU with the model stored on the phone.

## What stays on the phone

| Data | Where | How long |
| --- | --- | --- |
| The text you type and its translation | Memory of the app. Android may keep the text box contents while the app is in the recent apps, so it is still there when you return. | Until you clear it, or the app is removed from the recent apps or the phone restarts |
| Last language pair and the theme | The app's private settings (SharedPreferences) | Until you change them or uninstall the app |
| The model (bundled or imported) | The app's private storage (`no_backup` folder), plus the original file name and size of an imported model | Until you import another model or uninstall the app |

- Texts and translations are never written to the app's files or databases, and never to the system log.
- Android backup and device-to-device transfer are disabled for all of the app's data.
- To delete everything: uninstall the app, or use Settings > Apps > VoxNexus MT > Storage > Clear storage.

## Clipboard and files

- The app reads the clipboard only when you tap Paste, and writes to it only when you tap Copy.
- Import model opens the system file picker; the app reads only the file you pick, checks that it is a GGUF model
  and copies it into its private storage.

## System log

The app writes technical messages to the Android system log (logcat): model loading time, the CPU backend in use,
and error codes. It does not log the text you type or the translations. On most phones only the system and a
computer connected with USB debugging can read the log.

## Development builds

Debug builds, which developers make from source and which are not published, also:

- load a model from `/sdcard/Android/data/ai.voxnexus.mt.demo/files/model.gguf` if a developer copied one there;
- accept a test file over `adb` and write its sentences, translations and timings to the system log, for the
  automated tests in `tools/cloud/`.

Release builds do neither: the code paths are compiled out.

## Changes and contact

Changes to this statement are part of the repository history. Questions go to the issue tracker; report security
problems privately as described in [SECURITY.md](SECURITY.md).
