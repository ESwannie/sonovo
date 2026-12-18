<div align="center">

<img src="docs/banner.png" alt="Sonovo: a YouTube Music client for Android" width="100%">

<h1>Sonovo</h1>

**A fast, native YouTube Music client for Android, with Material 3 Expressive and Liquid Glass UI, Bit-Perfect USB output, Automix, Listen Together and advanced audiophile features.**

<sub>Sonovo is a fork of <a href="https://github.com/Clash-Projects/LastWave-native">LastWave</a> by Clash-Projects, licensed under GPL-3.0.</sub>

</div>

---

## Overview

Sonovo is a native YouTube Music client for Android that looks great and sounds even better. It gives you a clean, fluid design that adapts to your music.

For audio lovers, it packs Bit-Perfect USB DAC output, local FLAC playback, AutoEQ headphone presets with parametric EQ, smooth Automix transitions, Spotify Canvas & integration, and real-time synced lyrics, all in a lightweight app.

---

## Features

<table>
  <tr>
    <td width="50%" valign="top">

#### Playback
- Stream any track or video from YouTube Music
- Background playback with lockscreen & Android Auto controls
- Audio downloads with embedded tags & `.lrc` lyrics
- Download & cache for offline listening
- Skip silence & sleep timer

</td>
    <td width="50%" valign="top">

#### Audio
- Bit-Perfect USB DAC output (direct hardware bypass)
- Plays the FLAC and other music files on your device, untouched
- 15-band Parametric Equalizer & AutoEQ headphone presets
- Smart Automix transitions & smooth crossfade
- Audio normalization (ReplayGain / LUFS)
- Real-time tempo & pitch control

</td>
  </tr>
  <tr>
    <td width="50%" valign="top">

#### Lyrics & Discovery
- Live millisecond-synchronized lyrics (LRCLIB)
- Lyrics romanization for non-Latin scripts (Japanese, Korean, etc.)
- Multi-language lyrics translation
- Spotify Canvas & animated video backgrounds (Apple Music & Tidal)
- Personalized quick picks, mood radios & genre discovery
- Search songs, albums, artists, videos, and playlists

</td>
    <td width="50%" valign="top">

#### Library & Account
- Full library management & offline cached library
- Spotify Integration (Account login, Liked Songs sync & deep links)
- Import public playlists from Spotify & Apple Music
- YouTube Music account login & bidirectional sync
- Local & cloud playlists with custom reordering
- Custom audio tag editing & cover art selection

</td>
  </tr>
  <tr>
    <td width="50%" valign="top">

#### Social
- Listen together with friends in real time (Sonovo Jam, hosted by Sonovo)
- Built-in Last.fm scrobbler with background tracking
- Safe Discord Rich Presence with live album art
- Export and share lyrics as aesthetic quote cards

</td>
    <td width="50%" valign="top">

#### Interface
- Material 3 Expressive & Liquid Glass UI
- Real-time backdrop refraction shaders
- Dynamic Monet theming + 19 preset color palettes
- Light, Dark, Pure Black (AMOLED), and Dynamic modes
- Interactive home screen widgets & fluid tactile haptics

</td>
  </tr>
</table>

---



## Installation

Download the APK for the latest version and install it on an Android 7.0+ (API 24+) device. Optional audio features (Bit-Perfect output, AutoEQ presets) are under **Settings → Audio**.

## Building from Source

**Prerequisites:** OpenJDK 17+, and the Android SDK (API 37, `compileSdk = 37`) with CMake and the NDK for the native audio engine and USB driver.

```bash
git clone https://github.com/ESwannie/sonovo.git
cd sonovo
./gradlew assembleDebug   # APK: app/build/outputs/apk/debug/
```

Debug builds need no signing key. Release builds are always signed and refuse to fall back to the debug key, so `./gradlew assembleRelease` needs a keystore, given as `SIGNING_KEY` (base64) or as `RELEASE_STORE_FILE`, `RELEASE_STORE_PASSWORD`, `RELEASE_KEY_ALIAS` and, if different, `RELEASE_KEY_PASSWORD`. A plain local build uses `minSdk = 29`; `-PminSdk=24` builds for Android 7.0+.

---

## About LastWave

Sonovo is built on [LastWave](https://github.com/Clash-Projects/LastWave-native), created by Clash-Projects and contributors. If you like this app, consider supporting the original author.

## Acknowledgements

Sonovo is made possible thanks to these open-source projects:

- **[LastWave](https://github.com/Clash-Projects/LastWave-native)** — the app Sonovo is forked from; most of the code is theirs
- **[Metrolist](https://github.com/MetrolistGroup/Metrolist)** — InnerTubeX & stream resolving
- **[SimpMusic](https://github.com/maxrave-dev/SimpMusic)** — Canvas extraction & Liquid Glass inspiration
- **[InnerTune](https://github.com/z-huang/InnerTune)** — InnerTube extraction architecture
- **[Decent USB Audio Driver](https://github.com/silva96/decent-usb-audio-driver)** — Bit-perfect direct USB DAC audio engine
- **[AutoEQ](https://github.com/jaakkopasanen/AutoEq)** — Headphone & IEM frequency-response calibration targets
- **[NewPipe](https://github.com/TeamNewPipe/NewPipeExtractor)** — Stream extraction & media URL resolving
- **[SponsorBlock](https://sponsor.ajay.app/)** — Video segment detection for music video intro skit synchronization
- **[LRCLIB](https://lrclib.net/)** — Real-time millisecond-synchronized lyrics database

---

---

## License

Sonovo is free software under the [GNU General Public License v3.0](LICENSE). Copyright belongs to the LastWave authors for their code and to the Sonovo contributors for their changes.

## Disclaimer

Sonovo is an open-source, non-commercial application developed strictly for educational and research purposes.

- **No Affiliation:** This project is not affiliated with, funded, authorized, endorsed by, or in any way associated with Google LLC, YouTube, YouTube Music, Spotify, Apple Inc., Last.fm, or any of their subsidiaries.
- **Content Delivery:** Sonovo does not host or distribute copyrighted media. All playback streams and metadata are resolved on your device from public endpoints. The only server Sonovo runs is the Jam server, which relays playback state between people in a room and stores nothing.
- **Trademarks:** All product names, logos, trademarks, and registered trademarks belong to their respective owners.
