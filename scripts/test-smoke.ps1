<#
.SYNOPSIS
  On-device smoke test: launches Ambient, walks the dock, opens and closes Settings and All apps,
  launches nothing, and fails if Ambient crashed or lost focus. Screenshots go to out\smoke-<time>\.
#>
param([string]$Device)
. "$PSScriptRoot\_common.ps1"
$s = Resolve-Device $Device
$out = Join-Path $ProjectRoot ('out\smoke-' + (Get-Date -Format 'yyyyMMdd-HHmmss'))
New-Item -ItemType Directory -Force $out | Out-Null
function Shot([string]$name) {
    $remote = "/sdcard/ambient-$name.png"
    Invoke-Adb $s shell screencap -p $remote
    Invoke-Adb $s pull $remote (Join-Path $out "$name.png") | Out-Null
    Invoke-Adb $s shell rm $remote
}
function Keys([string]$codes, [double]$wait = 0.8) { Invoke-Adb $s shell "input keyevent $codes"; Start-Sleep -Milliseconds ([int]($wait * 1000)) }
function Top { ((Invoke-Adb $s shell "dumpsys activity activities | grep mResumedActivity") | Select-Object -First 1 | Out-String).Trim() }

Invoke-Adb $s logcat -c
Invoke-Adb $s shell input keyevent KEYCODE_WAKEUP
Invoke-Adb $s shell am start -W -n $Activity | Out-Null
Start-Sleep -Seconds 3
Shot '01-home'
Keys '22 22 22 21' ; Shot '02-dock-focus'
Keys '22 22 22 22 22 22 22 22 22 22 22 22 22 21 23' 1.5 ; Shot '03-settings'
Keys '4' ; Keys '22 23' 1.5 ; Shot '04-all-apps'
Keys '4' ; Shot '05-back-home'
$top = Top
$crash = Invoke-Adb $s logcat -d -b crash
$ok = ($top -match $Package) -and -not ($crash -match $Package)
"Resumed: $top" | Tee-Object -FilePath (Join-Path $out 'result.txt')
if ($ok) { Write-Host "PASS - screenshots in $out" -ForegroundColor Green }
else { Write-Host "FAIL - see $out and scripts\logs.ps1" -ForegroundColor Red; exit 1 }
