# Ambient

An Android TV Launcher aimed for performance and stability.

![Home screen](docs/images/home.png)

## Features

| | |
|---|---|
| **Depth clock** | The time is drawn between the wallpaper and its foreground (mountain, trees, skyline) using a precomputed mask. Bundled wallpapers ship hand-checked masks; your own photos get an automatic one when they have a clear skyline. |
| **Dock** | Installed TV apps, discovered through PackageManager, shown as brand tiles (TV banners or adaptive icons). Hold **select** (or press **Menu**) on an app to *Move*, *Remove from dock*, *Hide* or open *App info*. Newly installed apps are added automatically. |
| **All apps** | The `•••` tile: every launchable app, recently opened first. |
| **Wallpapers** | 14 bundled, licensed landscapes (see [ATTRIBUTION.md](ATTRIBUTION.md)), your own photos, collections, automatic rotation, and optional time-of-day matching using real sunrise/sunset. |
| **Date & weather** | `Dec 14 · ☼ 59°` from [Open-Meteo](https://open-meteo.com) (no key, no account). Location defaults to your time zone's city and can be searched in Settings. Works offline (the line just shows the date). |
| **Keep watching** | Shows Watch Next entries that apps publish to Android TV, with progress and resume. Hidden when there is nothing legitimate to show — see [limitations](docs/PLATFORM-LIMITATIONS.md#keep-watching). |
| **Now playing** | The current Spotify track and cover, beside the date (in place of the weather) and on the screensaver. **Select** opens Spotify; **hold select** plays or pauses. A paused track disappears after 10 minutes. Needs notification access (*Settings → Now playing*, or `scripts\enable-now-playing.ps1`). |
| **Screensaver** | After a set idle time on the home screen (*Settings → Appearance*; default 5 minutes, or off) the dock fades away and the clock, date and weather glide to the centre, drifting slightly each minute to protect the screen. *Background* sets what stays behind the clock: the wallpaper, a dimmed wallpaper, or black. The last two also soften the clock to protect the screen. Any button brings everything back; that first press only wakes. While Ambient's screensaver is enabled it replaces Google TV's on the home screen for up to 4 hours. |
| **Fonts** | *Settings → Appearance → Font*: the default (Roboto Flex, condensed clock) or Montserrat, applied to the clock and all text instantly. |
| **Settings** | Wallpaper, appearance, clock & date, weather, apps & dock, Keep watching, Android settings shortcuts, HDMI inputs (when the device has any), home-app status, credits. All remote-friendly. |

## Quick start (Windows, PowerShell)

Requirements: Android Studio (for its JDK and SDK) or JDK 17+ plus Android SDK platform-tools.
The TV needs *Developer options → USB debugging* (or *Network debugging*) enabled.

```powershell
.\scripts\connect.ps1 -Address 192.168.0.246     # accept the prompt on the TV
$env:AMBIENT_DEVICE = '192.168.0.246:5555'       # optional, for the other scripts
.\scripts\install.ps1 -Build                      # build release APK, install, compile, launch
```

Ambient now appears in the TV's app list. Open it from there at any time.

### Making the Home button open Ambient

Google TV's own launcher declares its HOME intent with a system-only priority, so choosing
another home app (which Ambient supports, *Settings → Device → Make Ambient the home app*) does
**not** change what the Home button opens on Google TV. Details and all options:
[docs/PLATFORM-LIMITATIONS.md](docs/PLATFORM-LIMITATIONS.md#home-button).

Recommended: turn on **Ambient Home button**, an opt-in accessibility service that only reacts to
the Home key and never reads screen content:

```powershell
.\scripts\enable-home-button.ps1        # opens Accessibility settings on the TV; switch it on there
.\scripts\enable-home-button.ps1 -Disable
```

### Restoring Google TV / removing Ambient

```powershell
.\scripts\restore-launcher.ps1   # Google TV home back as default (re-enables it if it was disabled)
.\scripts\uninstall.ps1          # turns off the Home-button service, restores Google TV, uninstalls
```

## Scripts

| Script | What it does |
|---|---|
| `build.ps1 [-Debug] [-Test]` | Builds the release (default) or debug APK; `-Test` runs unit tests + lint. |
| `connect.ps1 [-Address ip]` | Network ADB connect, or lists devices found over mDNS. |
| `inspect-device.ps1` | Read-only: model, firmware, CPU, memory, display mode, HOME candidates and priorities, TV features. |
| `install.ps1 [-Build] [-Debug]` | Installs/updates, installs startup profiles and AOT-compiles them, launches. |
| `launch.ps1` | Opens Ambient. |
| `test-smoke.ps1` | On-device smoke test with screenshots in `out\`. |
| `measure-performance.ps1` | Cold/hot start, frame timing during navigation, memory, idle CPU → `out\perf-*.txt`. |
| `logs.ps1 [-Follow] [-Save]` | Ambient's logs; `-Save` also captures meminfo/gfxinfo/activities. |
| `import-wallpapers.ps1 [-Path dir] [-Clear]` | Imports your photos (JPEG/PNG/WebP/HEIC): rotates upright, downsizes, strips location metadata, copies to the TV. Defaults to `.\wallpapers\`. Needs Python with `pillow` and `pillow-heif`. |
| `push-wallpaper.ps1 -Path …` | Copies already-prepared images as they are. |
| `enable-now-playing.ps1 [-Disable]` | Grants (or removes) the notification access that Now playing needs. |
| `grant-permissions.ps1 [-Revoke]` | Grants the optional `READ_TV_LISTINGS` permission for Keep watching. |
| `set-default-launcher.ps1` | Tries the standard default-home mechanisms and reports what the firmware does. |
| `enable-home-button.ps1` | Opens Accessibility settings (or `-Apply` / `-Disable` over ADB, with confirmation). |
| `restore-launcher.ps1` | Restores Google TV as the home app. |
| `uninstall.ps1` | Restores everything and uninstalls. |
| `optional\` | Device-specific, disruptive, never run automatically: disabling the Google TV home screen. Read its README first. |

## Using it

- **D-pad** moves focus; **select** opens; **Back** closes overlays (and does nothing on the home screen).
- **Hold select** (or **Menu**) on an app tile for its menu. In *Move* mode, ◀ ▶ moves the app; select or Back finishes.
- **Home** while Ambient is showing (with the Home-button service on) closes overlays and returns focus to the first app.
- Your own wallpapers: put photos in `wallpapers\` and run `scripts\import-wallpapers.ps1`, then pick them in *Settings → Wallpaper* (or set *Collection* to *My wallpapers*).

## Privacy

Ambient does not have analytics, ads, crash reporting or accounts. Its only network traffic is the
optional weather lookup (the chosen coordinates, at most every 30 minutes while the home screen is
visible) and, if apps publish Watch Next artwork by URL, those images. Spotify cover art given
as a web address is downloaded the same way. Settings stay on the device
and are excluded from cloud backup and device transfer.

Permissions: `INTERNET` (weather); `READ_TV_LISTINGS` (optional, Keep watching). The optional
Home-button accessibility service is off until you enable it, as is notification access for Now
playing. That access would let an app read notifications; Ambient's listener is empty and only Spotify's
media session is read.

## Building from source

```powershell
.\gradlew.bat assembleRelease      # app\build\outputs\apk\release\app-release.apk
.\gradlew.bat :app:testDebugUnitTest :app:lintRelease
```

Use the **release** build on the TV. Debug builds of Compose apps run largely interpreted and are
several times slower; they are for development only. The release variant is signed with the local
debug key so it can be sideloaded — use a real keystore before distributing.

Toolchain (verified, December 2026): Gradle 9.9.4, Android Gradle Plugin 9.5.3 (built-in Kotlin),
Kotlin/Compose compiler 2.5.0, Compose BOM 2026.12.00, compileSdk 37.2, targetSdk 36, minSdk 26.

## More documentation

- [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) — structure, rendering strategy, design decisions
- [docs/PERFORMANCE.md](docs/PERFORMANCE.md) — measured results and how to reproduce them
- [docs/PLATFORM-LIMITATIONS.md](docs/PLATFORM-LIMITATIONS.md) — what Android TV / Google TV allow, and what was verified
- [tools/README.md](tools/README.md) — wallpaper, mask and font asset pipeline
- [ATTRIBUTION.md](ATTRIBUTION.md) — photo and font credits
