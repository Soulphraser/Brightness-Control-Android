@echo off
setlocal enabledelayedexpansion
title Brightness Control Android uninstaller
cd /d "%~dp0"
set "ADB="
if exist "%~dp0files\platform-tools\adb.exe" set "ADB=%~dp0files\platform-tools\adb.exe"
if not defined ADB for %%P in (adb.exe) do if not "%%~$PATH:P"=="" set "ADB=%%~$PATH:P"
if not defined ADB if exist "%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe" set "ADB=%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe"
if not defined ADB (echo ADB not found. Run Install.bat once first, it downloads ADB. & goto :end)
"!ADB!" get-state >nul 2>&1 || (echo Handheld not connected. Plug it in with USB debugging on and try again. & goto :end)
echo Turning off Select Brightness and its helper (other accessibility services are left alone)...
"!ADB!" push "files\disable.sh" /data/local/tmp/sb_disable.sh >nul 2>&1
"!ADB!" shell sh /data/local/tmp/sb_disable.sh
"!ADB!" shell rm -f /data/local/tmp/sb_disable.sh >nul 2>&1
"!ADB!" usb >nul 2>&1
timeout /t 4 /nobreak >nul
"!ADB!" wait-for-device >nul 2>&1
echo Removing the app...
"!ADB!" uninstall io.github.selectbrightness
echo Done.
:end
echo.
pause
