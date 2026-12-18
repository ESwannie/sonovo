# Sonovo for Google TV: implementation plan

## What already exists
The repo already contains LastWave's Android TV app. It is not a new project, it is a build flavour of `:app`:

- `app/src/tv/` holds about 5,800 lines of Compose for TV: browse, search, library, player, lyrics, queue, settings, Jam, recognition. Entry point is `TvActivity` with a Leanback launcher intent and a banner.
- `./gradlew :app:assembleDebug -PandroidTv=true` switches the source sets and manifest to the TV ones. The phone build is untouched when the flag is off.
- CI already has a `tv` matrix variant (`release.yml`, `release-assets.yml`).
- The application id is `com.sonovo.app`, same as the phone.

So the work is: make the TV build match the phone's Sonovo state, prove it runs, then decide how to ship it.

## Phase 1: Bring the TV build in line (about half a day)
1. **Lossless and addon removal.** `TvManagementScreens.kt` and `TvPlayerActions.kt` still mention modules/addons. Remove them the same way as the phone (the helper's removal list is the template). Done when `grep -ri "addon\|lossless\|NativeSecrets" app/src/tv` is empty.
2. **Telegram and Discord links.** Remove from `TvSettingsScreen` / `TvSettingsIntegrations` if present.
3. **Jam.** Invite host is already changed to `jam.sonovo.co.za` (manifest and `TvActivity`). Check the TV Jam screen has no station or room-count UI (removed on phone).
4. **Rebrand leftovers.**
   - `Theme.LastWave.Tv` is internal, leave it.
   - URL schemes `lastwave://auth-callback`, `jam`, `sync` are shared with the phone, change both together or not at all.
   - Replace `tv_banner.xml` and `tv_launcher_icon.xml` with Sonovo artwork. The TV banner must be 320x180 dp and show the app name.
5. **CI asset name.** Rename `LastWave-tv-v*.apk` to `Sonovo-tv-v*.apk` in both workflows and the release notes table.

## Phase 2: Build and run (about half a day)
1. `JAVA_HOME="C:/Program Files/Microsoft/jdk-21.0.13.103-hotspot" ./gradlew :app:assembleDebug -PandroidTv=true`
2. Test on a Google TV emulator (Android Studio, "Google TV" 1080p, API 34) first. Needs no hardware.
3. Then on a real Google TV or Chromecast with Google TV over `adb connect <tv-ip>:5555` (enable developer options and network debugging on the TV).
4. Checklist: launches from the TV home row with the banner, every screen reachable with D-pad only, focus never gets lost, Back always exits cleanly, playback survives screen-off, Jam join by code works, sign-in works (see risk below).

## Phase 3: Known TV risks to check
- **Sign-in.** Typing a Google password on a remote is poor. `TvBrowserLogin.kt` suggests a browser-based flow. Verify it works, or add a "sign in on your phone" code flow if it does not.
- **Native audio.** The Oboe/EQ pipeline is shared. Confirm it initialises on TV chipsets (many are 32-bit ARM). Check that the ABI list in `build.gradle.kts` includes `armeabi-v7a`.
- **minSdk.** TV release notes say Android 10+. Older Android TV boxes will not install it.
- **Google Cast.** Not needed on TV itself, make sure the Cast code path is not initialised there.

## Phase 4: Shipping (decision needed, not before the legal checklist)
- **Sideload APK** from the GitHub release: simplest, same as the phone, works today. Only once the source repo is public (GPL).
- **Play Store (TV track):** needs the 320x180 banner, Leanback declaration, a store listing and a Google Play developer account. Realistically unlikely to pass review for an unofficial YouTube Music client, so do not plan around it.
- The landing page must not offer a TV download until the same legal checks are done as for the phone APK.

## Open questions for you
1. Do you have a Google TV or Chromecast with Google TV to test on, or should we start on the emulator only?
2. Sideload only, or do you want to try the Play Store later?
3. Do you want a Sonovo TV banner designed now, or after the build runs?
