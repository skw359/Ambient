<#
.SYNOPSIS
  Installs (or updates) Ambient and compiles it with its profile for fast startup.
  Does not change the default launcher.
.EXAMPLE
  .\scripts\install.ps1            # release build
  .\scripts\install.ps1 -Debug
  .\scripts\install.ps1 -Build     # build first
#>
param([string]$Device, [switch]$Debug, [switch]$Build, [switch]$NoLaunch)
. "$PSScriptRoot\_common.ps1"
$s = Resolve-Device $Device
if ($Build) { & "$PSScriptRoot\build.ps1" -Debug:$Debug }
$variant = if ($Debug) { 'debug' } else { 'release' }
$apk = Join-Path $ProjectRoot "app\build\outputs\apk\$variant\app-$variant.apk"
if (-not (Test-Path $apk)) { throw "No APK at $apk. Run scripts\build.ps1 first (or pass -Build)." }
Write-Step "Installing $variant build"
Invoke-Adb $s install -r $apk
if (-not $Debug) {
    # The profile installer writes Ambient's (and Compose's) startup profiles on first launch;
    # compiling afterwards gives the same result Android's background dexopt reaches later.
    Write-Step 'First launch (installs startup profiles)'
    Invoke-Adb $s shell am start -W -n $Activity
    Start-Sleep -Seconds 10
    Write-Step 'Compiling with the installed profiles'
    Invoke-Adb $s shell cmd package compile -m speed-profile -f $Package
}
if (-not $NoLaunch) { Invoke-Adb $s shell am start -W -n $Activity }
