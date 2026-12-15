<#
.SYNOPSIS
  Shows Ambient's log output (crashes, wallpaper/weather/app-list messages).
.EXAMPLE
  .\scripts\logs.ps1                 # dump current buffer
  .\scripts\logs.ps1 -Follow         # stream
  .\scripts\logs.ps1 -Save           # write logs + diagnostics to out\
#>
param([string]$Device, [switch]$Follow, [switch]$Save)
. "$PSScriptRoot\_common.ps1"
$s = Resolve-Device $Device
$filter = 'Ambient*:V AndroidRuntime:E ActivityTaskManager:I *:S'
if ($Save) {
    $out = Join-Path $ProjectRoot ('out\diagnostics-' + (Get-Date -Format 'yyyyMMdd-HHmmss'))
    New-Item -ItemType Directory -Force $out | Out-Null
    Invoke-Adb $s logcat -d -v threadtime | Out-File -Encoding utf8 (Join-Path $out 'logcat.txt')
    Invoke-Adb $s shell dumpsys meminfo $Package | Out-File -Encoding utf8 (Join-Path $out 'meminfo.txt')
    Invoke-Adb $s shell dumpsys gfxinfo $Package | Out-File -Encoding utf8 (Join-Path $out 'gfxinfo.txt')
    Invoke-Adb $s shell dumpsys activity activities | Out-File -Encoding utf8 (Join-Path $out 'activities.txt')
    Write-Host "Saved to $out" -ForegroundColor Green
    return
}
if ($Follow) { Invoke-Adb $s logcat -v time $filter.Split(' ') } else { Invoke-Adb $s logcat -d -v time $filter.Split(' ') }
