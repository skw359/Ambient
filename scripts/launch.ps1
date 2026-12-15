<# .SYNOPSIS Opens Ambient on the TV (same as choosing it in the app list). #>
param([string]$Device)
. "$PSScriptRoot\_common.ps1"
$s = Resolve-Device $Device
Invoke-Adb $s shell am start -W -n $Activity
