<#
.SYNOPSIS
  Restores the original Google TV home screen as the default: re-enables it if it was disabled by
  scripts\optional\replace-google-tv-home.ps1, makes it the preferred HOME activity again, and
  sends you home. Safe to run any time.
#>
param([string]$Device)
. "$PSScriptRoot\_common.ps1"
$s = Resolve-Device $Device
$stockPkg = $StockLauncher.Split('/')[0]
Write-Step 'Re-enabling Google TV packages (no-op if already enabled)'
Invoke-Adb $s shell pm enable --user 0 $stockPkg
Invoke-Adb $s shell pm enable --user 0 com.google.android.tungsten.setupwraith
Write-Step 'Making Google TV the preferred home again'
Invoke-Adb $s shell cmd package set-home-activity $StockLauncher
Invoke-Adb $s shell "dumpsys role | grep -A1 'name=android.app.role.HOME'"
Invoke-Adb $s shell input keyevent KEYCODE_HOME
Write-Host 'Google TV home restored. Ambient stays installed and can be opened from the app list.' -ForegroundColor Green
