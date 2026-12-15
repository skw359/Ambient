<#
.SYNOPSIS
  Imports your own photos (JPEG, PNG, WebP, HEIC/HEIF) into Ambient on the TV.

  Each photo is rotated upright (EXIF), converted to JPEG, downsized to what a TV needs
  (~2560 px wide, usually under 1 MB) and stripped of metadata such as GPS location, then copied
  into Ambient's wallpaper folder. Nothing on screen is touched; Ambient picks the photos up the
  next time its home screen is shown and adds a depth effect where it finds a clear skyline.

  Requires Python 3 with:  python -m pip install pillow pillow-heif
.EXAMPLE
  .\scripts\import-wallpapers.ps1                     # imports .\wallpapers\
  .\scripts\import-wallpapers.ps1 -Path D:\Photos\Best
  .\scripts\import-wallpapers.ps1 -Clear              # remove previously imported photos first
#>
param([string]$Path, [string]$Device, [string]$Python = 'python', [switch]$Clear)
. "$PSScriptRoot\_common.ps1"
$s = Resolve-Device $Device
if (-not $Path) { $Path = Join-Path $ProjectRoot 'wallpapers' }
if (-not (Test-Path $Path)) { throw "No folder at $Path" }
$staging = Join-Path $ProjectRoot 'out\wallpapers-tv'
if (Test-Path $staging) { Remove-Item -Recurse -Force $staging }

Write-Step "Preparing photos from $Path"
& $Python (Join-Path $ProjectRoot 'tools\wallpapers\import_photos.py') $Path $staging
if ($LASTEXITCODE -ne 0) { throw 'Conversion failed (is pillow-heif installed? python -m pip install pillow pillow-heif)' }

$dest = "/sdcard/Android/data/$Package/files/wallpapers"
Invoke-Adb $s shell mkdir -p $dest
if ($Clear) {
    Write-Step 'Removing previously imported photos'
    Invoke-Adb $s shell "rm -f $dest/*"
}
Write-Step 'Copying to the TV'
Get-ChildItem $staging -Filter *.jpg | ForEach-Object { Invoke-Adb $s push $_.FullName "$dest/" | Out-Null; "  $($_.Name)" }
Write-Host "Done. In Ambient: Settings > Wallpaper (choose a photo, or Collection > My wallpapers)." -ForegroundColor Green
