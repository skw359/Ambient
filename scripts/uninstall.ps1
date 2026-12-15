<#
.SYNOPSIS
  Removes Ambient after restoring Google TV as the home screen and turning off Ambient's optional
  accessibility service. Also deletes Ambient's settings and imported wallpapers on the TV.
#>
param([string]$Device)
. "$PSScriptRoot\_common.ps1"
$s = Resolve-Device $Device
& "$PSScriptRoot\enable-home-button.ps1" -Device $s -Disable
& "$PSScriptRoot\restore-launcher.ps1" -Device $s
Write-Step 'Uninstalling Ambient'
Invoke-Adb $s uninstall $Package
