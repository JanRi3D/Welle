# Welle

[Releases](https://github.com/JanRi3D/Welle/releases) · [Version 1](https://github.com/JanRi3D/Welle/tree/v1)

<p align="center">
  <img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" width="160" alt="Welle logo">
</p>

Welle is a DAB+ and web radio for car radios and tablets running **Android 4.1 or newer**.
Plug in a USB adapter to listen over the antenna, or use web radio without one.
Control it with the touchscreen, a rotary knob or supported steering wheel buttons.

There are no accounts, no advertising and no tracking. Menus are in English and German.

> [!NOTE]
> This is version 2, a complete rewrite. It has no release yet, so [build it yourself](#building)
> to try it. The latest download is [Welle 1.2.0](https://github.com/JanRi3D/Welle/releases/tag/v1.2.0).

[Screenshots](#screenshots) · [How to use](#how-to-use) · [Settings](#settings) · [Known issues](#known-issues) · [Building](#building)

## Screenshots

<img src="docs/images/radio.png" width="1280" alt="Radio screen with the station and song, a large Pause button, the picture from the station and six presets">

<img src="docs/images/stations.png" width="1280" alt="List of all stations from A to Z, with a star on each saved one">

<img src="docs/images/scan.png" width="1280" alt="Finished scan in the day colours, with 12 stations found and a large Listen button">

<img src="docs/images/web-radio.png" width="1280" alt="Web radio search by name, country and genre">

<img src="docs/images/look.png" width="1280" alt="Look settings with colours for dawn, day, dusk and night">

The songs and pictures in the screenshots are made up.

## How to use

Install Welle on the radio and open it while parked. The large coloured button is always
the next step.

### DAB+

You need the USB adapter that reports itself as **DAB USB Dongle** with the USB number `16c0:05dc`.
Welle doesn’t support other adapters.

1. Plug in the adapter and its antenna, and open Welle.
2. Allow access when Android asks.
3. Tap **Scan stations**, then **Start scan**. Do this by a window or outside, not in a car park.
4. Tap **Listen**.

After the first scan, Welle asks whether it should start with the car.

### Web radio

Open **Settings › Web radio**. Search by name, country or genre, open a playlist
(`.m3u`, `.m3u8` or `.pls`), or type the address of a stream.

**Mobile data** on the same page sets the sound quality and a monthly limit.

### While you listen

- **Presets:** hold an empty place to save the station there. Hold a saved one to replace, move or remove it.
- **Go back:** tap the **30** button to hear the last 30 seconds again, up to 10 minutes back.
  **Pause** goes on from where you stopped, and **Live** returns to the broadcast.
- **Songs:** tap **Keep song** to note the title. Find it later under **Stations › Songs**.
- **Traffic news:** Welle switches to the news on DAB+ and then back to your station. Tap **Skip** to leave early.
- **No signal:** Welle looks for the station on another frequency, or continues over the internet if the
  broadcaster offers that. You can turn both off under **Settings › General**.

## Settings

- **Radio screen:** choose 4, 6, 8, 12 or no presets on the screen, and which system bars are hidden.
- **Steering wheel:** tap a line, then press the button that should do it.
- **Sound:** set the volume during navigation, even out loud and quiet stations, and turn traffic news on or off.
- **Look:** let the colours follow the sun, or open a theme file.
- **Station logos:** download them from the broadcasters, or choose your own pictures.
- **Backup:** save stations, presets, songs, logos, themes and settings in one file on the device or a USB stick.

Updating from version 1 keeps your stations and presets. Both APKs have to be signed with the same key.

## Known issues

- Version 2 has only been tested on emulators with a simulated adapter, on Android 4.1 and 17.
  It hasn’t been tried on a car radio or with a real adapter yet.
- Older DAB stations that send MP2 sound stay silent if the device has no decoder for it. DAB+ stations aren’t affected.
- Web stations that send Ogg, Opus or FLAC don’t play.
- Some car radios keep their steering wheel buttons to themselves. No app can use those.

## Building

Use JDK 21, Android SDK 36.1, NDK 23.2.8568313 and CMake 3.22.1. Run these commands from the project root.

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

On Windows, use `.\gradlew.bat`. The debug and signed release APKs use different signing keys,
so uninstall one before you install the other.

## License

Copyright © 2026 Jan Ried. Welle uses the [GNU Affero General Public License v3.0](LICENSE).
These components have their own licenses:

- The [DAB library](https://github.com/hradio/omri-usb) by IRT and the Reed-Solomon codec by Phil Karn use the
  [LGPL 2.1](app/src/main/assets/licenses/LGPL-2.1-irtdab.txt). See the
  [changes made for Welle](app/src/main/cpp/irtdab/WELLE-PATCHES.md).
- [Conscrypt](https://github.com/google/conscrypt) and [Kotlin](https://github.com/JetBrains/kotlin) use the
  [Apache License 2.0](app/src/main/assets/licenses/Apache-2.0.txt). Conscrypt contains
  [BoringSSL](app/src/main/assets/licenses/BoringSSL.txt).
- [Barlow](https://github.com/jpt/barlow) uses the [SIL Open Font License 1.1](app/src/main/assets/licenses/OFL-Barlow.txt).
- Mozilla’s root certificates use the [Mozilla Public License 2.0](app/src/main/assets/licenses/MPL-2.0-cacerts.txt).
