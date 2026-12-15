<#
.SYNOPSIS
  Read-only device inspection: model, Android/firmware, CPU, memory, display, launchers and
  TV capabilities. Changes nothing on the device.
#>
param([string]$Device)
. "$PSScriptRoot\_common.ps1"
$s = Resolve-Device $Device
Write-Step 'Device'
foreach ($p in 'ro.product.manufacturer', 'ro.product.model', 'ro.product.device', 'ro.build.version.release',
               'ro.build.version.sdk', 'ro.build.id', 'ro.build.fingerprint', 'ro.product.cpu.abilist', 'ro.soc.model') {
    '{0,-28} {1}' -f $p, (Invoke-Adb $s shell getprop $p)
}
Write-Step 'Memory'
Invoke-Adb $s shell 'cat /proc/meminfo | head -3'
Write-Step 'Display'
Invoke-Adb $s shell wm size
Invoke-Adb $s shell wm density
Invoke-Adb $s shell "dumpsys display | grep -o 'mActiveSfDisplayMode=[^}]*}'"
Write-Step 'HOME activities (highest priority wins on the Home button)'
Invoke-Adb $s shell cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.HOME
Write-Step 'HOME role holder'
Invoke-Adb $s shell "dumpsys role | grep -A1 'name=android.app.role.HOME'"
Write-Step 'TV features'
Invoke-Adb $s shell "pm list features | grep -iE 'leanback|live_tv|hdmi'"
Write-Step 'Ambient'
Invoke-Adb $s shell "dumpsys package $Package | grep -E 'versionName|READ_TV_LISTINGS: granted' "
