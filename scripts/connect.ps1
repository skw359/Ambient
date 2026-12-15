<#
.SYNOPSIS
  Connects to an Android TV over network ADB (Developer options > Network debugging / USB debugging).
  Without -Address it lists devices advertised over mDNS. Accept the "Allow debugging" prompt on the TV.
.EXAMPLE
  .\scripts\connect.ps1 -Address 192.168.0.246
#>
param([string]$Address)
. "$PSScriptRoot\_common.ps1"
if (-not $Address) {
    Write-Step 'Devices advertising ADB on the network'
    & $Adb mdns services
    Write-Step 'Connected devices'
    & $Adb devices -l
    Write-Host "`nRun again with -Address <ip>[:port] to connect." -ForegroundColor Yellow
    return
}
if ($Address -notmatch ':') { $Address = "${Address}:5555" }
& $Adb connect $Address
Start-Sleep -Seconds 2
& $Adb devices -l
Write-Host "If it shows 'unauthorized', accept the prompt on the TV (choose 'Always allow'), then run this again." -ForegroundColor Yellow
Write-Host "Tip: `$env:AMBIENT_DEVICE = '$Address' makes the other scripts use this device."
