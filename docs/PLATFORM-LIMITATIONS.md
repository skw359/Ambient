# Platform and firmware limitations

Findings from the target device (Chromecast with Google TV 4K, Android 12, STTL.241013.003) and
from AOSP source. "Verified" means observed on the device.

## Home button

| Mechanism | Result on Google TV | Status |
|---|---|---|
| Declaring a `HOME` activity | Ambient becomes a candidate (priority 0) | Verified |
| `RoleManager` HOME role request (*Settings → Device → Make Ambient the home app*) | System dialog appears and the role is granted… | Verified |
| `cmd package set-home-activity` (`scripts\set-default-launcher.ps1`) | …and the preferred activity is recorded… | Verified |
| Pressing **Home** after either of the above | **Still opens Google TV.** `com.google.android.apps.tv.launcherx` declares its HOME filter with priority 2 and the setup wizard's `RecoveryActivity` with priority 1. Android's resolver returns a strictly higher-priority match before consulting the user's preference, and only system apps may use priority > 0. | Verified |
| **Ambient Home button** accessibility service (opt-in) | Intercepts the Home key and opens Ambient; also brings Ambient back if the Google TV home screen appears another way. Declares no window-content access and listens to window events from the Google TV launcher package only. | Implemented; **not verified on device** — enabling an accessibility service over ADB was intentionally not done without the owner's action. Turn it on in *Settings → Accessibility → Ambient Home button* and press Home. |
| Disabling `launcherx` (and the setup wizard recovery screen) | Makes Ambient the only eligible home app. Disruptive: Google TV home, recommendations and Google TV profiles stop working until re-enabled; OTAs may re-enable. | Provided only as `scripts\optional\replace-google-tv-home.ps1` (typed confirmation, reversible). **Not run.** |

Ambient is always reachable from the TV's app list (it also declares `LEANBACK_LAUNCHER`). Leaving
an app with **Back** returns to Ambient when it launched that app (verified); pressing **Home**
goes to Google TV unless one of the options above is used.

During testing the role was set to Ambient and then restored to Google TV; the device was left with
Google TV as its home app.

## Keep watching

Watch Next (`TvContract.WatchNextPrograms`) access for a non-system app, from AOSP
`packages/providers/TvProvider` (Android 12):

- Without permissions a query returns only rows the caller published.
- With `android.permission.READ_TV_LISTINGS` (runtime, `dangerous`; grantable in Settings or with
  `pm grant`) the provider also returns every app's rows that are `searchable=1` (the default).
- `ACCESS_ALL_EPG_DATA` / `ACCESS_WATCHED_PROGRAMS` are `signature|privileged` — unavailable to a
  sideloaded launcher.

On the test device, with the permission granted, the table returned **no rows**. Major streaming
apps on Google TV generally publish continue-watching data to Google's own services rather than to
this table, and that data is not readable by other launchers. Ambient therefore shows the row only
when entries exist, never fabricates history, and shows no sample data in the product. The card
layout (title, `S3 E2`, progress, provider, resume via the app's `intent_uri`) is implemented but
has not been seen with real data on this device.

## Other integrations

| Feature | Notes |
|---|---|
| HDMI / tuner inputs | Listed from `TvInputManager` (passthrough inputs) when the device has `live_tv` and a TV app can open them. The Chromecast has no inputs, so the section says so. Untested with real inputs. |
| Android settings shortcuts | Each shortcut is resolved to one concrete, non-stub activity (some actions resolve to two screens or to framework stubs on Google TV). Verified. |
| Default home app screen | `android.settings.HOME_SETTINGS` resolves to PermissionController's picker on this firmware and is offered as a shortcut. Verified to open. |
| Importing wallpapers | *Import an image* is shown only if an app handles `GET_CONTENT image/*` (one does on this device; the flow itself was not exercised). `scripts\push-wallpaper.ps1` was verified, including the automatic depth mask. |
| Automatic depth masks | Best with a clear sky above a solid horizon. A mask is kept only when the sky/ground split is confident (≥ 0.45) *and* the area above the line is calm (smoother than below it, or smooth in absolute terms); otherwise the clock simply sits in front. Tested on 13 personal photos: the two true skylines (mountain ridge, lake shore) were accepted and indoor photos (a dog on a couch) rejected. Bright clouds can still occasionally read as foreground. Depth can be turned off per user in Settings. |
| App tiles | Built from each app's TV banner (flat-edged banners are letterboxed on their own background colour) or adaptive icon. Apps with neither get their legacy icon on a neutral tile. |
| Reading other apps' data | Ambient does not and cannot read history, profiles or accounts inside streaming apps. |

## Screensaver

Ambient's screensaver runs inside the launcher (not as a system `DreamService`), so it only appears
while Ambient's home screen is in front. To stop Google TV's screensaver from starting first, Ambient
holds `keepScreenOn` while its screensaver is enabled and the home screen is idle, released after
4 hours of continuous screensaver so the TV's own sleep and standby rules still apply. With the
setting **Off**, Google TV's screensaver behaves exactly as before. The preview, centring and wake
behaviour were verified on the device; the 4-hour hand-off was not observed directly.

## Not verified

- Behaviour on 4K-UI devices and other vendors' Android TV builds (layout is resolution-independent by design).
- The Home-button accessibility service (see above).
- Weather while offline on device (logic: cached value shown up to 3 h, then the line shows the date only).
- HDMI input shortcuts and Watch Next cards with real data.
