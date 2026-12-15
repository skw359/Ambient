# Optional, device-specific: replacing the Google TV home screen

**Not part of Ambient and never run automatically.** Read this before using anything here.

On Google TV the stock launcher (`com.google.android.apps.tv.launcherx`) declares its HOME intent
filter with priority 2, and the setup wizard's recovery screen
(`com.google.android.tungsten.setupwraith`) with priority 1. Only system apps may use priorities
above 0, and Android always picks a strictly higher-priority match before honouring the user's
default-home choice. Selecting Ambient as the home app therefore has no effect on the Home button.

Ways to get Ambient on the Home button, least invasive first:

1. **Ambient Home button** (recommended): an opt-in accessibility service inside Ambient.
   Turn it on in *Settings > Accessibility > Ambient Home button* or with
   `scripts\enable-home-button.ps1`. Nothing is disabled; turning it off restores stock behaviour.
2. **Disable the stock launcher** with `replace-google-tv-home.ps1` below. This removes Google TV's
   home screen, its recommendations and profile switcher for the device user until re-enabled, and
   disables the setup wizard's recovery HOME screen. Firmware updates may re-enable either package.
   Undo with `restore-google-tv-home.ps1` (or `..\restore-launcher.ps1`).

Both scripts only use `pm disable-user` / `pm enable` for user 0. No root, no system partition
changes, no uninstalling.
