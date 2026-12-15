# Shared helpers for Ambient's ADB scripts. Dot-source this file: . "$PSScriptRoot\_common.ps1"
#
# Device selection: pass -Device to a script, or set $env:AMBIENT_DEVICE (e.g. "192.168.0.246:5555").
# If neither is set and exactly one device is connected, that device is used.

$ErrorActionPreference = 'Stop'
$script:ProjectRoot = Split-Path -Parent $PSScriptRoot
$script:Package = 'com.ambient.launcher'
$script:Activity = 'com.ambient.launcher/.MainActivity'
$script:StockLauncher = 'com.google.android.apps.tv.launcherx/.home.HomeActivity'

function Find-Adb {
    $candidates = @()
    if ($env:ANDROID_HOME) { $candidates += Join-Path $env:ANDROID_HOME 'platform-tools\adb.exe' }
    if ($env:ANDROID_SDK_ROOT) { $candidates += Join-Path $env:ANDROID_SDK_ROOT 'platform-tools\adb.exe' }
    $candidates += Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe'
    foreach ($c in $candidates) { if (Test-Path $c) { return $c } }
    $onPath = Get-Command adb -ErrorAction SilentlyContinue
    if ($onPath) { return $onPath.Source }
    throw 'adb not found. Install Android SDK platform-tools or set ANDROID_HOME.'
}

function Set-JavaHome {
    if ($env:JAVA_HOME -and (Test-Path (Join-Path $env:JAVA_HOME 'bin\java.exe'))) { return }
    $jbr = 'C:\Program Files\Android\Android Studio\jbr'
    if (Test-Path (Join-Path $jbr 'bin\java.exe')) { $env:JAVA_HOME = $jbr; return }
    throw 'JDK not found. Install Android Studio or set JAVA_HOME to a JDK 17+.'
}

$script:Adb = Find-Adb

function Resolve-Device([string]$Device) {
    if ($Device) { return $Device }
    if ($env:AMBIENT_DEVICE) { return $env:AMBIENT_DEVICE }
    $lines = & $script:Adb devices | Select-Object -Skip 1 | Where-Object { $_ -match '\tdevice$' }
    $serials = @($lines | ForEach-Object { ($_ -split "`t")[0] })
    if ($serials.Count -eq 1) { return $serials[0] }
    if ($serials.Count -eq 0) { throw 'No authorized device. Run scripts\connect.ps1 first.' }
    throw "Several devices connected ($($serials -join ', ')). Pass -Device or set `$env:AMBIENT_DEVICE."
}

# Simple function (no param block) so ADB flags such as -n or -W pass through untouched.
# Usage: Invoke-Adb <serial> <adb arguments...>
function Invoke-Adb {
    $serial = $args[0]
    $rest = @($args | Select-Object -Skip 1)
    # Windows PowerShell turns any native stderr line into an error record; show those as
    # warnings instead of aborting (adb and dumpsys write harmless notices to stderr).
    $prev = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        & $script:Adb -s $serial @rest 2>&1 | ForEach-Object {
            if ($_ -is [System.Management.Automation.ErrorRecord]) { Write-Warning $_.ToString() } else { $_ }
        }
    } finally {
        $ErrorActionPreference = $prev
    }
}

function Write-Step([string]$Text) { Write-Host "`n== $Text" -ForegroundColor Cyan }
