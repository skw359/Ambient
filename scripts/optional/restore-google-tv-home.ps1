<# .SYNOPSIS Undoes replace-google-tv-home.ps1 (re-enables Google TV home and makes it default). #>
param([string]$Device)
& "$PSScriptRoot\..\restore-launcher.ps1" -Device $Device
