<#
.SYNOPSIS
  Attempts to make Ambient the default home app and reports what the firmware actually does.

  On Google TV (e.g. Chromecast with Google TV, Android 12) this records Ambient as the preferred
  HOME activity, but the Home button still opens Google TV: its launcher declares its HOME intent
  filter with a system-only priority, and Android picks a strictly higher-priority match before it
  consults the user's preference. See docs\PLATFORM-LIMITATIONS.md for the options that do work
  (the opt-in "Home button" accessibility service, or scripts\optional\).

  Fully reversible with scripts\restore-launcher.ps1. Does not disable anything.
#>
param([string]$Device)
. "$PSScriptRoot\_common.ps1"
$s = Resolve-Device $Device
Write-Step 'Setting Ambient as the preferred HOME activity'
Invoke-Adb $s shell cmd package set-home-activity $Activity
Write-Step 'HOME role holder now'
Invoke-Adb $s shell "dumpsys role | grep -A1 'name=android.app.role.HOME'"
Write-Step 'What the Home button resolves to'
$resolved = (Invoke-Adb $s shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME | Select-Object -Last 1).Trim()
$resolved
if ($resolved -like "$Package/*") {
    Write-Host 'Ambient is now the home app. Press Home to try it.' -ForegroundColor Green
} else {
    Write-Host "The firmware still routes Home to $resolved (higher intent priority)." -ForegroundColor Yellow
    Write-Host 'Options: enable "Ambient Home button" (scripts\enable-home-button.ps1), or see scripts\optional\.' -ForegroundColor Yellow
}
