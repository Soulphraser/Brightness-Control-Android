@echo off
setlocal enabledelayedexpansion
title Brightness Control Android - start helper
cd /d "%~dp0"
set "ADB="
if exist "%~dp0files\platform-tools\adb.exe" set "ADB=%~dp0files\platform-tools\adb.exe"
if not defined ADB for %%P in (adb.exe) do if not "%%~$PATH:P"=="" set "ADB=%%~$PATH:P"
if not defined ADB if exist "%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe" set "ADB=%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe"
if not defined ADB (echo ADB not found. Run Install.bat first, it downloads ADB. & goto :end)
"!ADB!" get-state >nul 2>&1 || (echo Handheld not connected. Plug it in with USB debugging on and try again. & goto :end)
echo Starting the Select helper...
"!ADB!" push "files\launch-helper.sh" /data/local/tmp/sb_launch_helper.sh >nul 2>&1
"!ADB!" shell sh /data/local/tmp/sb_launch_helper.sh
:end
echo.
pause
