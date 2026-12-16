<#
.SYNOPSIS
  Gives Ambient the notification access it needs to show what Spotify is playing. Equivalent to
  allowing "Ambient Now playing" under the TV's Notification access settings. Remove with -Disable.
#>
param([string]$Device, [switch]$Disable)
. "$PSScriptRoot\_common.ps1"
$s = Resolve-Device $Device
$verb = if ($Disable) { 'disallow_listener' } else { 'allow_listener' }
Invoke-Adb $s shell cmd notification $verb "$Package/$Package.media.NowPlayingListener"
Start-Sleep -Seconds 2   # Android updates the list a moment later
Invoke-Adb $s shell settings get secure enabled_notification_listeners
