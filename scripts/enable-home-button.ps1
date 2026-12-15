<#
.SYNOPSIS
  Helps turn on the optional "Ambient Home button" accessibility service, which makes the remote's
  Home button open Ambient on Google TV. It does not read screen content; see the README.

  By default this opens Android's Accessibility settings on the TV so you can switch it on with the
  remote (Accessibility > Ambient Home button). -Apply writes the setting over ADB instead, after
  asking for confirmation. -Disable removes it again.
#>
param([string]$Device, [switch]$Apply, [switch]$Disable)
. "$PSScriptRoot\_common.ps1"
$s = Resolve-Device $Device
$svc = "$Package/$Package.system.HomeButtonService"
$current = (Invoke-Adb $s shell settings get secure enabled_accessibility_services | Out-String).Trim()
if ($current -eq 'null') { $current = '' }
$entries = @($current.Split(':') | Where-Object { $_ })
if ($Disable) {
    $remaining = @($entries | Where-Object { $_ -ne $svc })
    if ($remaining.Count -eq 0) {
        Invoke-Adb $s shell settings delete secure enabled_accessibility_services
    } else {
        Invoke-Adb $s shell settings put secure enabled_accessibility_services ($remaining -join ':')
    }
    Write-Host 'Ambient Home button turned off.' -ForegroundColor Green
    return
}
if (-not $Apply) {
    Invoke-Adb $s shell am start -a android.settings.ACCESSIBILITY_SETTINGS
    Write-Host 'Accessibility settings are open on the TV: choose "Ambient Home button" and turn it on.' -ForegroundColor Yellow
    return
}
if ($entries -contains $svc) { Write-Host 'Already enabled.'; return }
$answer = Read-Host "Enable the Ambient Home button accessibility service on $s? (yes/no)"
if ($answer -ne 'yes') { Write-Host 'Cancelled.'; return }
Invoke-Adb $s shell settings put secure enabled_accessibility_services (($entries + $svc) -join ':')
Invoke-Adb $s shell settings put secure accessibility_enabled 1
Write-Host 'Enabled. Press Home on the remote to try it. Undo with -Disable.' -ForegroundColor Green
