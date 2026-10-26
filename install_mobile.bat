@echo off
setlocal enabledelayedexpansion

echo ========================================================
echo   WidJett Android Fast Deploy (Wireless Debugging)
echo ========================================================

:: Locate adb
set "ADB_BIN=adb"
where adb >nul 2>nul
if %ERRORLEVEL% NEQ 0 (
    if exist "%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe" (
        set "ADB_BIN=%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe"
    ) else if exist "C:\Android\Sdk\platform-tools\adb.exe" (
        set "ADB_BIN=C:\Android\Sdk\platform-tools\adb.exe"
    )
)

echo [*] Checking connected devices...
"%ADB_BIN%" devices

cd /d "%~dp0android"

echo.
echo [*] Building and installing debug APK to your device...
call gradlew.bat installDebug

if %ERRORLEVEL% EQU 0 (
    echo.
    echo ========================================================
    echo [OK] App successfully installed on your phone!
    echo [*] Launching WidJett...
    echo ========================================================
    "%ADB_BIN%" shell am start -n com.widjett.app/.MainActivity
) else (
    echo.
    echo ========================================================
    echo [ERROR] Installation failed!
    echo Please make sure your phone is still connected via
    echo Wireless Debugging in Android Studio / ADB.
    echo ========================================================
)

if "%1" neq "--no-pause" (
    pause
)
