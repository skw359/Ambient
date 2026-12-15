<#
.SYNOPSIS
  Grants Ambient's one optional runtime permission, READ_TV_LISTINGS, so the Keep watching row can
  read Watch Next entries that apps publish. Equivalent to Settings > Keep watching > Allow access.
  Revoke with -Revoke.
#>
param([string]$Device, [switch]$Revoke)
. "$PSScriptRoot\_common.ps1"
$s = Resolve-Device $Device
$verb = if ($Revoke) { 'revoke' } else { 'grant' }
Invoke-Adb $s shell pm $verb $Package android.permission.READ_TV_LISTINGS
Invoke-Adb $s shell "dumpsys package $Package | grep 'READ_TV_LISTINGS: granted'"
