# Privacy

VoxNexus MT for Android translates on the phone. This statement covers the APKs built from this repository and
published on its Releases page. The short version, also shown in the app under About > Privacy:

> Everything stays on this phone. The app has no network access and collects no data. It uses the microphone only
> while you hold the speak button: the audio is recognized on the phone and never stored. Your texts and
> translations are not written to storage. Your settings and imported models are kept in the app's private storage,
> are not backed up, and are deleted when you uninstall the app.

## No network, no data collection

- The only permission the app requests is the microphone (`RECORD_AUDIO`), asked for when you first hold the speak
  button. It has no `INTERNET` permission, so Android does not let it open network connections. (The manifest also
  lists one permission that AndroidX defines for the app's own internal broadcasts; it grants nothing.) The links in
  the app, to the models' download pages and to license texts, open in your browser, and so does the VoxHub SDK
  button (www.voxnexus.ai/app/voxedge, where you apply for the SDK).
- There are no accounts, ads, analytics, crash reporting or other third-party services in the app. The only
  libraries are Android Jetpack, Kotlin, the voxnexus-mt.cpp engine and the VoxNexus-sherpa-mnn speech recognition
  runtime; the full list is in the SBOM attached to each release and under About > Open-source licenses.
- Translation and speech recognition run entirely on the phone's CPU with the models stored on the phone.

## What stays on the phone

| Data | Where | How long |
| --- | --- | --- |
| The text you type and its translation | Memory of the app. Android may keep the text box contents while the app is in the recent apps, so it is still there when you return. | Until you clear it, or the app is removed from the recent apps or the phone restarts |
| Last language pair and the theme | The app's private settings (SharedPreferences) | Until you change them or uninstall the app |
| Audio while you hold the speak button | Memory of the app, in small pieces that go straight to the speech recognizer | Recognized and dropped while you speak; nothing is kept after the release |
| The model (bundled or imported) | The app's private storage (`no_backup` folder), plus the original file name and size of an imported model | Until you import another model or uninstall the app |
| Speech models (bundled or imported) | The app's private storage (`no_backup` folder): the model files with their LICENSE and NOTICE, plus the file name and size of an imported zip | Until you import another speech model of the language or uninstall the app |

- Texts, audio, recognized speech and translations are never written to the app's files or databases, and never to
  the system log.
- Android backup and device-to-device transfer are disabled for all of the app's data.
- To delete everything: uninstall the app, or use Settings > Apps > VoxNexus MT > Storage > Clear storage.

## Microphone

- The app records only while your finger is on the speak button (Android shows its microphone indicator meanwhile),
  and stops when you lift it or when the app goes to the background. A hold also ends by itself after 60 seconds.
- Recording uses the speech recognition audio source; on Android 11 and later it is marked as privacy-sensitive, so
  that no other app can record at the same time.
- The audio goes in pieces of 60 ms to the speech recognizer on the phone; the recognized text is put into the text
  box, as if you had typed it.
- If you deny the permission, everything else works as before; you can allow it later in the app settings.

## Clipboard and files

- The app reads the clipboard only when you tap Paste, and writes to it only when you tap Copy.
- Import model opens the system file picker; the app reads only the file you pick, checks that it is a GGUF model
  and copies it into its private storage. Import speech model does the same with a VoxNexus ASR model zip and keeps
  only its model, LICENSE and NOTICE files.

## System log

The app writes technical messages to the Android system log (logcat): model loading time, the CPU backend in use,
and error codes. It does not log the text you type or the translations. On most phones only the system and a
computer connected with USB debugging can read the log.

## Development builds

Debug builds, which developers make from source and which are not published, also:

- load a model from `/sdcard/Android/data/ai.voxnexus.mt.demo/files/model.gguf`, and speech models from `asr/zh/`
  and `asr/en/` in the same folder, if a developer copied them there;
- accept a test file over `adb` and write its sentences, translations and timings to the system log, for the
  automated tests in `tools/cloud/`;
- accept a WAV file over `adb`, recognize it as if it had been spoken and write the recognized text and its
  translation to the system log (the same tests).

Release builds do neither: the code paths are compiled out.

## Changes and contact

Changes to this statement are part of the repository history. Questions go to the issue tracker; report security
problems privately as described in [SECURITY.md](SECURITY.md).
