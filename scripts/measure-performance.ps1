<#
.SYNOPSIS
  Repeatable performance measurements on the connected TV, written to out\perf-<time>.txt:
    - start after a force-stop and hot start (returning from another app), via am start -W.
      With Now Playing turned on, Android restarts Ambient's process for its notification listener
      right after the force-stop, so that is not a true cold start; the report says which it was.
    - frame timing while navigating the dock (paced D-pad input from monkey, arrow keys only)
    - memory (PSS) and CPU used while idle on the home screen
  Use the release build (scripts\install.ps1); debug builds are several times slower.
.EXAMPLE
  .\scripts\measure-performance.ps1 -Runs 5
#>
param([string]$Device, [int]$Runs = 5, [int]$NavEvents = 150, [int]$IdleSeconds = 60)
. "$PSScriptRoot\_common.ps1"
$s = Resolve-Device $Device
$outDir = Join-Path $ProjectRoot 'out'
New-Item -ItemType Directory -Force $outDir | Out-Null
$report = Join-Path $outDir ('perf-' + (Get-Date -Format 'yyyyMMdd-HHmmss') + '.txt')
function Log([string]$t) { $t; Add-Content -Encoding utf8 $report $t }

function Get-StartMs([string[]]$out) {
    $line = $out | Where-Object { $_ -match 'TotalTime:\s*(\d+)' } | Select-Object -First 1
    if ($line -match 'TotalTime:\s*(\d+)') { return [int]$Matches[1] } else { return $null }
}
function Summarize([int[]]$v) {
    $sorted = $v | Sort-Object
    $median = $sorted[[int][math]::Floor(($sorted.Count - 1) / 2)]
    'min {0} ms, median {1} ms, max {2} ms (n={3})' -f $sorted[0], $median, $sorted[-1], $sorted.Count
}

Log ("Ambient performance - {0} - device {1}" -f (Get-Date), $s)
Log ((Invoke-Adb $s shell getprop ro.product.model) + ' / Android ' + (Invoke-Adb $s shell getprop ro.build.version.release) + ' / ' + (Invoke-Adb $s shell getprop ro.build.id))
Log ((Invoke-Adb $s shell "dumpsys package dexopt | grep -A2 '\[$Package\]' | tail -1") | Out-String).Trim()

Write-Step 'Start after a force-stop'
$cold = @()
$alreadyRunning = 0
for ($i = 0; $i -lt $Runs; $i++) {
    Invoke-Adb $s shell am force-stop $Package
    Start-Sleep -Seconds 2
    if ((Invoke-Adb $s shell "pidof $Package || true" | Out-String).Trim()) { $alreadyRunning++ }
    $cold += Get-StartMs (Invoke-Adb $s shell am start -W -n $Activity)
    Start-Sleep -Seconds 3
}
Log ('Start after a force-stop (first frame): ' + (Summarize $cold))
Log ("  Process already running again before the start: $alreadyRunning of $Runs (0 = true cold starts)")

Write-Step 'Hot start'
$hot = @()
for ($i = 0; $i -lt $Runs; $i++) {
    Invoke-Adb $s shell am start -W -a android.settings.SETTINGS | Out-Null
    Start-Sleep -Seconds 2
    $hot += Get-StartMs (Invoke-Adb $s shell am start -W -n $Activity)
    Start-Sleep -Seconds 2
}
Log ('Hot start (from another app): ' + (Summarize $hot))

Write-Step 'Frame timing during dock navigation'
$monkey = "monkey -p $Package -c android.intent.category.LEANBACK_LAUNCHER -s 42 --throttle 120 --pct-nav 100 --pct-majornav 0 --pct-touch 0 --pct-motion 0 --pct-trackball 0 --pct-syskeys 0 --pct-appswitch 0 --pct-anyevent 0 --pct-flip 0 --pct-pinchzoom 0 --pct-rotation 0"
Invoke-Adb $s shell "$monkey 60" *> $null   # warm-up
Invoke-Adb $s shell dumpsys gfxinfo $Package reset | Out-Null
Invoke-Adb $s shell "$monkey $NavEvents" *> $null
$gfx = Invoke-Adb $s shell dumpsys gfxinfo $Package
$gfx | Where-Object { $_ -match 'Total frames|Janky frames:|percentile|Slow UI|Frame deadline missed:' } | ForEach-Object { Log $_.Trim() }

Write-Step 'Memory'
Invoke-Adb $s shell dumpsys meminfo $Package | Where-Object { $_ -match 'TOTAL PSS|Java Heap:|Native Heap:|Graphics:|Code:' } | ForEach-Object { Log $_.Trim() }

Write-Step "Idle CPU over $IdleSeconds s"
$pidText = (Invoke-Adb $s shell pidof $Package | Out-String).Trim()
function Get-Ticks { $f = ((Invoke-Adb $s shell "cat /proc/$pidText/stat") | Out-String).Trim().Split(' '); [int]$f[13] + [int]$f[14] }
$t1 = Get-Ticks
Start-Sleep -Seconds $IdleSeconds
$t2 = Get-Ticks
$cpuSec = ($t2 - $t1) / 100.0
Log ('Idle CPU: {0:N2} CPU-seconds in {1} s ({2:N2}% of one core)' -f $cpuSec, $IdleSeconds, (100 * $cpuSec / $IdleSeconds))
Write-Host "`nReport: $report" -ForegroundColor Green
