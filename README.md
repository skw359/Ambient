# Ambient

An Android TV launcher built for performance and stability.

![Home screen](docs/images/home.png)

## Features

- **Depth clock.** The time sits between the wallpaper and its foreground, such as a mountain or a skyline. Bundled wallpapers come with hand-checked masks, and your own photos get one automatically when they have a clear skyline.
- **Dock.** Shows your installed TV apps as brand tiles. Hold **select** (or press **Menu**) on an app to move, remove, hide it or open its App info. New apps are added automatically.
- **All apps.** The `•••` tile lists every launchable app, most recently opened first.
- **Wallpapers.** Fourteen bundled, licensed landscapes (see [ATTRIBUTION.md](ATTRIBUTION.md)), your own photos, collections, automatic rotation and optional time-of-day matching.
- **Date and weather.** Weather comes from [Open-Meteo](https://open-meteo.com), which needs no key or account. Offline, only the date appears.
- **Keep watching.** Shows Watch Next entries that apps publish to Android TV, with progress and resume. See [the limitations](docs/PLATFORM-LIMITATIONS.md#keep-watching).
- **Now playing.** Shows the current Spotify track and cover art. Select opens Spotify, and holding select plays or pauses. It needs notification access, which you can grant in *Settings → Now playing*.
- **Screensaver.** After a set idle time (five minutes by default), the dock fades away and the clock moves to the centre, drifting slightly each minute to protect the screen. While it is enabled, it replaces Google TV's screensaver on the home screen for up to four hours.
- **Fonts.** Choose Roboto Flex or Montserrat in *Settings → Appearance → Font*.

Everything is controlled from the remote, and most settings live in the in-app Settings screen.

## Quick start (Windows, PowerShell)

You need Android Studio (for its JDK and SDK), or JDK 17+ with Android SDK platform-tools. On the TV, turn on *Developer options → USB debugging* or *Network debugging*.

```powershell
.\scripts\connect.ps1 -Address 192.168.0.246     # accept the prompt on the TV
$env:AMBIENT_DEVICE = '192.168.0.246:5555'       # optional, for the other scripts
.\scripts\install.ps1 -Build                      # build release APK, install, compile, launch
```

### Making the Home button open Ambient

Google TV's launcher claims the HOME intent with a system-only priority, so choosing Ambient as the home app does not change what the Home button opens. See [docs/PLATFORM-LIMITATIONS.md](docs/PLATFORM-LIMITATIONS.md#home-button) for details.

The recommended fix is the **Ambient Home button** accessibility service. It is opt-in, reacts only to the Home key and never reads screen content.

```powershell
.\scripts\enable-home-button.ps1        # opens Accessibility settings on the TV
.\scripts\enable-home-button.ps1 -Disable
```

### Restoring Google TV or removing Ambient

```powershell
.\scripts\restore-launcher.ps1   # makes Google TV the home app again
.\scripts\uninstall.ps1          # turns off the Home-button service, restores Google TV, uninstalls
```

## Scripts

| Script | What it does |
|---|---|
| `build.ps1 [-Debug] [-Test]` | Builds the release APK, or debug with `-Debug`. `-Test` also runs unit tests and lint. |
| `connect.ps1 [-Address ip]` | Connects over network ADB, or lists devices found over mDNS. |
| `inspect-device.ps1` | Reads device details and HOME candidates. It changes nothing. |
| `install.ps1 [-Build] [-Debug]` | Installs or updates Ambient, compiles startup profiles and launches it. |
| `launch.ps1` | Opens Ambient. |
| `test-smoke.ps1` | Runs an on-device smoke test and saves screenshots to `out\`. |
| `measure-performance.ps1` | Measures start-up time, frame timing, memory and idle CPU. |
| `logs.ps1 [-Follow] [-Save]` | Shows Ambient's logs. `-Save` also captures diagnostics. |
| `import-wallpapers.ps1 [-Path dir] [-Clear]` | Imports your photos, rotating and resizing them and stripping location data. Needs Python with `pillow` and `pillow-heif`. |
| `push-wallpaper.ps1 -Path …` | Copies images that are already prepared. |
| `enable-now-playing.ps1 [-Disable]` | Grants or removes notification access for Now playing. |
| `grant-permissions.ps1 [-Revoke]` | Grants or removes the optional permission for Keep watching. |
| `set-default-launcher.ps1` | Tries the standard default-home methods and reports the result. |
| `enable-home-button.ps1` | Opens Accessibility settings, or applies the change with `-Apply` or `-Disable`. |
| `restore-launcher.ps1` | Makes Google TV the home app again. |
| `uninstall.ps1` | Restores everything and uninstalls Ambient. |
| `optional\` | Disruptive, device-specific scripts that never run automatically. Read its README first. |

## Using it

- **D-pad** moves focus, **select** opens, and **Back** closes overlays.
- **Hold select** (or **Menu**) on an app tile to open its menu. In *Move* mode, ◀ and ▶ move the app.
- To use your own wallpapers, put photos in `wallpapers\`, run `scripts\import-wallpapers.ps1`, then choose *My wallpapers* in *Settings → Wallpaper*.

## Privacy

Ambient does not have analytics, ads, crash reporting or accounts. Its only network traffic is the optional weather lookup, plus artwork that apps or Spotify publish as a web address. Settings stay on the device and are excluded from cloud backup.

Ambient requests `INTERNET` for weather and, optionally, `READ_TV_LISTINGS` for Keep watching. Both the Home-button service and notification access are off until you turn them on.

## Building from source

```powershell
.\gradlew.bat assembleRelease      # app\build\outputs\apk\release\app-release.apk
.\gradlew.bat :app:testDebugUnitTest :app:lintRelease
```

Use the **release** build on the TV, since debug builds of Compose apps run several times slower. The release variant is signed with the local debug key, so use a real keystore before you distribute it.

## More documentation

- [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md): structure and design decisions
- [docs/PERFORMANCE.md](docs/PERFORMANCE.md): measured results and how to reproduce them
- [docs/PLATFORM-LIMITATIONS.md](docs/PLATFORM-LIMITATIONS.md): what Android TV and Google TV allow
- [tools/README.md](tools/README.md): the wallpaper, mask and font asset pipeline
- [ATTRIBUTION.md](ATTRIBUTION.md): photo and font credits
