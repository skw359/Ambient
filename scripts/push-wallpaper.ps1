<#
.SYNOPSIS
  Copies landscape photos into Ambient's wallpaper folder on the TV (no storage permission needed).
  Ambient picks them up when the home screen is shown and computes a depth mask automatically when
  the photo has a clear skyline.
.EXAMPLE
  .\scripts\push-wallpaper.ps1 -Path C:\Pictures\alps.jpg, C:\Pictures\coast.jpg
#>
param([Parameter(Mandatory)][string[]]$Path, [string]$Device)
. "$PSScriptRoot\_common.ps1"
$s = Resolve-Device $Device
$dest = "/sdcard/Android/data/$Package/files/wallpapers/"
Invoke-Adb $s shell mkdir -p $dest
foreach ($p in $Path) {
    if (-not (Test-Path $p)) { Write-Warning "Skipping missing file $p"; continue }
    Invoke-Adb $s push $p $dest
}
Write-Host 'Done. Open Ambient > Settings > Wallpaper (or wait for the next home screen visit).' -ForegroundColor Green
