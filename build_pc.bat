@echo off
setlocal enabledelayedexpansion

echo ========================================================
echo   WidJett PC Builder (PyInstaller Standalone EXE)
echo ========================================================
echo.

set "ROOT_DIR=%~dp0"
cd /d "%ROOT_DIR%"

echo [*] Cleaning previous build artifacts...
if exist "dist\widjett.exe" del /f /q "dist\widjett.exe"

echo [*] Compiling single-file Windows executable with PyInstaller...
py -m PyInstaller --clean widjett.spec

if %ERRORLEVEL% NEQ 0 (
    echo.
    echo ========================================================
    echo   [ERROR] PyInstaller build failed!
    echo ========================================================
    pause
    exit /b 1
)

if not exist release mkdir release
copy /y "dist\widjett.exe" "release\WidJett-Windows.exe" >nul

echo.
echo ========================================================
echo   [OK] Windows PC Build Completed Successfully!
echo ========================================================
echo   Executable locations:
echo     - dist\widjett.exe
echo     - release\WidJett-Windows.exe
echo ========================================================
echo.
pause
exit /b 0
