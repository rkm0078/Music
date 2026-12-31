# Music

A minimal offline MP3 player with a red waveform icon and a black AMOLED interface.

**Android 8+** · Java · `in.rkm.music` · v1.1

> The library needs permission to read shared audio. Music declares no internet permission. The screenshots use fictional tracks. Audio files are not included.

[Release notes](https://github.com/rkm0078/Music/releases/tag/v1.1) · [Music-1.1.apk](https://github.com/rkm0078/Music/releases/download/v1.1/Music-1.1.apk) · [SHA256SUMS](https://github.com/rkm0078/Music/releases/download/v1.1/SHA256SUMS)

## Screenshots

| MP3 library | Now playing | Audio access |
| :---: | :---: | :---: |
| <img src="docs/screenshots/library.png" alt="MP3 library" width="235"> | <img src="docs/screenshots/active.png" alt="Now playing" width="235"> | <img src="docs/screenshots/access.png" alt="Audio access" width="235"> |

These screens were rendered from the app with simulated data.

## Features

- Browse locally indexed MP3 songs in one list. The player skips ringtones, alarms and notification sounds.
- Play, pause, seek and skip tracks. Shuffle changes the queue order. Repeat-one loops a single track.
- Use background playback and system media controls. Tracks without embedded artwork get a locally drawn landscape.

## Build and test

Open the project in Android Studio with JDK 17 and Android SDK 36. On Linux or macOS, run

```sh
./gradlew testDebugUnitTest assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/`. The release attachment uses a development signing certificate. Signing keys are excluded.

12 tests passed in a simulated Android 15 environment. The tests do not verify physical-device behavior.

[Usage and implementation notes](docs/GUIDE.md) · [Release information](RELEASE.md)
