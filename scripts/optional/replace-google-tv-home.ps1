<#
.SYNOPSIS
  OPTIONAL and disruptive: disables the Google TV home screen for user 0 so the Home button falls
  through to Ambient. Read scripts\optional\README.md first. Undo: restore-google-tv-home.ps1.
#>
param([string]$Device)
. "$PSScriptRoot\..\_common.ps1"
$s = Resolve-Device $Device
$model = (Invoke-Adb $s shell getprop ro.product.model | Out-String).Trim()
Write-Host @"
This will run on $s ($model):
  pm disable-user --user 0 com.google.android.apps.tv.launcherx
  pm disable-user --user 0 com.google.android.tungsten.setupwraith
and then make Ambient the preferred home app.

Effects: the Google TV home screen, its recommendations and Google TV profile switching stop
working until you run restore-google-tv-home.ps1. Firmware updates may undo this.
"@ -ForegroundColor Yellow
$answer = Read-Host 'Type REPLACE to continue'
if ($answer -cne 'REPLACE') { Write-Host 'Cancelled. Nothing was changed.'; return }
$installed = (Invoke-Adb $s shell pm path $Package | Out-String).Trim()
if (-not $installed) { throw 'Ambient is not installed; refusing to disable the only home screen.' }
Invoke-Adb $s shell pm disable-user --user 0 com.google.android.apps.tv.launcherx
Invoke-Adb $s shell pm disable-user --user 0 com.google.android.tungsten.setupwraith
Invoke-Adb $s shell cmd package set-home-activity $Activity
Invoke-Adb $s shell input keyevent KEYCODE_HOME
Write-Host 'Done. Press Home to check. Undo any time with restore-google-tv-home.ps1.' -ForegroundColor Green
