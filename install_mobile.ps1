# WidJett Android Fast Deploy (Wireless Debugging)
Write-Host "========================================================" -ForegroundColor Cyan
Write-Host "  WidJett Android Fast Deploy (Wireless Debugging)      " -ForegroundColor Cyan
Write-Host "========================================================" -ForegroundColor Cyan

# Locate adb (compatible with Windows PowerShell 5.1 and PowerShell 7+)
$adbCmd = Get-Command adb -ErrorAction SilentlyContinue
$adbPath = if ($adbCmd) { $adbCmd.Source } else { $null }
if (-not $adbPath) {
    $candidates = @(
        "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe",
        "C:\Android\Sdk\platform-tools\adb.exe"
    )
    foreach ($candidate in $candidates) {
        if (Test-Path $candidate) {
            $adbPath = $candidate
            break
        }
    }
    if (-not $adbPath) {
        $adbPath = "adb"
    }
}

Write-Host "`n[*] Connected ADB Devices:" -ForegroundColor Yellow
$deviceLines = & $adbPath devices
$deviceLines | ForEach-Object { Write-Host $_ }

$hasDevice = $deviceLines | Where-Object { $_ -match "\sdevice$" }
if (-not $hasDevice) {
    Write-Host "`n[ERROR] No authorized ADB device connected." -ForegroundColor Red
    Write-Host "Connect your phone via USB or Wireless Debugging, then run:" -ForegroundColor Yellow
    Write-Host "  & `"$adbPath`" connect <phone-ip>:<port>" -ForegroundColor Gray
    exit 1
}

$androidDir = Join-Path $PSScriptRoot "android"
Push-Location $androidDir
try {
    Write-Host "`n[*] Building and installing debug APK..." -ForegroundColor Yellow
    & .\gradlew.bat installDebug

    if ($LASTEXITCODE -eq 0) {
        Write-Host "`n[OK] App successfully installed on your phone!" -ForegroundColor Green
        Write-Host "[*] Launching WidJett..." -ForegroundColor Cyan
        & $adbPath shell am start -n com.widjett.app/.MainActivity
    } else {
        Write-Host "`n[ERROR] Build/Install failed. Check wireless debugging connection." -ForegroundColor Red
        exit 1
    }
} finally {
    Pop-Location
}
