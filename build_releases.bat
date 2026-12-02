@echo off
setlocal enabledelayedexpansion

echo ========================================================
echo   WidJett Release Builder (Windows EXE + Android APK)
echo ========================================================
echo.

set "ROOT_DIR=%~dp0"
cd /d "%ROOT_DIR%"

if not exist release mkdir release

echo --------------------------------------------------------
echo [1/2] Building Windows Desktop EXE (PyInstaller)
echo --------------------------------------------------------
py -m PyInstaller --clean widjett.spec
if %ERRORLEVEL% NEQ 0 (
    echo [ERROR] PyInstaller build failed!
    goto :error
)

echo.
echo --------------------------------------------------------
echo [2/2] Building Android APK (Gradle assembleDebug)
echo --------------------------------------------------------
cd android
call gradlew.bat assembleDebug
cd /d "%ROOT_DIR%"
if %ERRORLEVEL% NEQ 0 (
    echo [ERROR] Android build failed!
    goto :error
)

echo.
echo --------------------------------------------------------
echo Copying binaries to release\ folder...
echo --------------------------------------------------------

copy /y "dist\widjett.exe" "release\WidJett-Windows.exe" >nul
copy /y "android\app\build\outputs\apk\debug\app-debug.apk" "release\WidJett-Android.apk" >nul

echo.
echo ========================================================
echo   [OK] Release Builds Ready in release\ folder:
echo ========================================================
echo   1. Windows EXE : release\WidJett-Windows.exe
echo   2. Android APK : release\WidJett-Android.apk
echo ========================================================
echo You can now upload both files directly to GitHub Releases!
echo.
pause
exit /b 0

:error
echo.
echo ========================================================
echo   [FAILED] One of the builds encountered an error.
echo ========================================================
pause
exit /b 1
