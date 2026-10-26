# WidJett Android Fast Deploy (Wireless Debugging)
Write-Host "========================================================" -ForegroundColor Cyan
Write-Host "  WidJett Android Fast Deploy (Wireless Debugging)      " -ForegroundColor Cyan
Write-Host "========================================================" -ForegroundColor Cyan

# Locate adb
$adbPath = (Get-Command adb -ErrorAction SilentlyContinue)?.Source
if (-not $adbPath) {
    $fallbackPath = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
    if (Test-Path $fallbackPath) {
        $adbPath = $fallbackPath
    } else {
        $adbPath = "adb"
    }
}

Write-Host "`n[*] Connected ADB Devices:" -ForegroundColor Yellow
& $adbPath devices

$androidDir = Join-Path $PSScriptRoot "android"
Push-Location $androidDir

Write-Host "`n[*] Building and installing debug APK..." -ForegroundColor Yellow
& .\gradlew.bat installDebug

if ($LASTEXITCODE -eq 0) {
    Write-Host "`n[OK] App successfully installed on your phone!" -ForegroundColor Green
    Write-Host "[*] Launching WidJett..." -ForegroundColor Cyan
    & $adbPath shell am start -n com.widjett.app/.MainActivity
} else {
    Write-Host "`n[ERROR] Build/Install failed. Check wireless debugging connection." -ForegroundColor Red
}

Pop-Location
