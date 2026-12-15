<#
.SYNOPSIS
  Builds Ambient. Release (default) is R8-minified, non-debuggable and signed with the local debug
  key so it can be sideloaded; it is the build to use day to day and for performance testing.
.EXAMPLE
  .\scripts\build.ps1            # release APK
  .\scripts\build.ps1 -Debug     # debuggable APK (slower: Compose runs interpreted/JIT)
  .\scripts\build.ps1 -Test      # unit tests + lint
#>
param([switch]$Debug, [switch]$Test)
. "$PSScriptRoot\_common.ps1"
Set-JavaHome
Push-Location $ProjectRoot
try {
    if ($Test) {
        & .\gradlew.bat :app:testDebugUnitTest :app:lintRelease --console=plain
        if ($LASTEXITCODE -ne 0) { throw 'Tests or lint failed.' }
        Write-Host 'Unit tests and lint passed. Reports: app\build\reports\' -ForegroundColor Green
        return
    }
    $task = if ($Debug) { 'assembleDebug' } else { 'assembleRelease' }
    & .\gradlew.bat $task --console=plain
    if ($LASTEXITCODE -ne 0) { throw 'Build failed.' }
    $variant = if ($Debug) { 'debug' } else { 'release' }
    $apk = Join-Path $ProjectRoot "app\build\outputs\apk\$variant\app-$variant.apk"
    Write-Host "Built $apk ($([math]::Round((Get-Item $apk).Length / 1MB, 1)) MB)" -ForegroundColor Green
} finally { Pop-Location }
