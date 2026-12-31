# Music 1.1

A local MP3 player for Android 8 and later. Package `in.rkm.music`. The app works offline, contains no bundled songs and requests no internet permission.

## Appearance in 1.1

The adaptive icon uses a compact five-bar play symbol on pure black. The song list, player and setup screen share the red accent. The preset covers use a red sunset palette for tracks without embedded artwork. No audio files are modified.

## Listening

Tap Allow access to read the phone’s shared audio library. On Android 13 or later, the app requests Music and audio access. Android 8 through 12 use the older read-only shared storage permission.

Only songs indexed as music with an .mp3 filename extension are listed, regardless of capitalization. Ringtones, alarms, notification sounds, deleted items, private downloads inside other apps and files hidden from Android’s media library will not appear. If a song is missing, check that a real MP3 is in the public Music folder and let Android finish scanning it. Renaming another format to .mp3 does not convert it.

Tap a row to play. The top shuffle button starts a randomized order. In Now Playing, red means enabled. The repeat-one button loops the current track on completion. Previous and Next still change tracks. With repeat off, playback stops at the end of the list. The down arrow returns to the library while music continues. Android media controls are available during playback. If a track has no artwork, the app draws a landscape on the device.

## Build and test

Open this directory in Android Studio with JDK 17 and Android SDK 36, or run `./gradlew testDebugUnitTest assembleDebug`. The Gradle wrapper downloads its dependencies on first use. The supplied universal APK was compiled separately with Android SDK 36, AAPT2, D8, zipalign and apksigner using a private development certificate. Signing credentials are excluded. Self-built APKs signed with another key cannot update that build in place.

Tests use Robolectric with simulated Android 15, synthetic media rows and simulated player callbacks. The preview uses fictional song metadata and original placeholder art. No audio is bundled or streamed. Actual MP3 decoding, Bluetooth controls, background behavior and installation on a physical Realme phone still need device testing.
