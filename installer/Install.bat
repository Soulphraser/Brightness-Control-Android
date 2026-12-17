@echo off
setlocal enabledelayedexpansion
title Brightness Control Android installer
cd /d "%~dp0"
echo.
echo  ==========================================================
echo    Brightness Control Android v1.0 - Retroid Pocket Classic
echo    SELECT + VOLUME = brightness, VOLUME alone = volume
echo  ==========================================================
echo.

call :findadb
if not defined ADB (
  echo  [X] Could not find or download ADB. Check your internet connection and try again.
  goto :end
)

echo  [1/7] Looking for your handheld...
"!ADB!" start-server >nul 2>&1
set TRIES=0
:waitloop
set "STATE="
"!ADB!" get-state > "%TEMP%\sb_state.txt" 2>&1
set /p STATE=<"%TEMP%\sb_state.txt"
if "!STATE!"=="device" goto :found
set /a TRIES+=1
if !TRIES! EQU 1 (
  echo.
  echo      Not connected yet. On the handheld:
  echo        - Settings ^> About ^> tap "Build number" 7 times, then
  echo          Settings ^> System ^> Developer options ^> turn on "USB debugging"
  echo        - Plug it into this PC with a USB cable that carries data
  echo        - If a box asks "Allow USB debugging?", tick "Always allow" and tap Allow
  echo.
  echo      Waiting up to 2 minutes...
)
if !TRIES! GEQ 60 (
  echo  [X] No handheld found. Last status: !STATE!
  goto :end
)
timeout /t 2 /nobreak >nul
goto :waitloop

:found
"!ADB!" shell getprop ro.product.model > "%TEMP%\sb_model.txt" 2>&1
set /p MODEL=<"%TEMP%\sb_model.txt"
echo        Found: !MODEL!
echo !MODEL! | findstr /i /c:"Retroid Pocket Classic" >nul
if errorlevel 1 (
  echo.
  echo  [*] This was made and tested for the Retroid Pocket Classic.
  echo      It may still work on other Android 14 handhelds, but that is untested.
  choice /c YN /m "     Install anyway"
  if errorlevel 2 goto :end
)

echo  [2/7] Installing the app...
"!ADB!" install -r "files\SelectBrightness.apk" > "%TEMP%\sb_install.txt" 2>&1
findstr /c:"Success" "%TEMP%\sb_install.txt" >nul
if errorlevel 1 (
  findstr /c:"INSTALL_FAILED_UPDATE_INCOMPATIBLE" "%TEMP%\sb_install.txt" >nul
  if not errorlevel 1 (
    echo        Replacing an older copy signed differently...
    "!ADB!" uninstall io.github.selectbrightness >nul 2>&1
    "!ADB!" install "files\SelectBrightness.apk" > "%TEMP%\sb_install.txt" 2>&1
  )
)
findstr /c:"Success" "%TEMP%\sb_install.txt" >nul
if errorlevel 1 (
  echo  [X] Install failed:
  type "%TEMP%\sb_install.txt"
  goto :end
)

echo  [3/7] Copying setup script...
"!ADB!" push "files\enable.sh" /data/local/tmp/sb_enable.sh >nul 2>&1

echo  [4/7] Granting permissions and switching it on...
set "RESULT="
"!ADB!" shell sh /data/local/tmp/sb_enable.sh > "%TEMP%\sb_result.txt" 2>&1
for /f "usebackq delims=" %%R in ("%TEMP%\sb_result.txt") do set "RESULT=%%R"
"!ADB!" shell rm -f /data/local/tmp/sb_enable.sh >nul 2>&1

echo  [5/7] Starting the Select helper...
"!ADB!" push "files\launch-helper.sh" /data/local/tmp/sb_launch_helper.sh >nul 2>&1
"!ADB!" shell mkdir -p /sdcard/SelectBrightness >nul 2>&1
"!ADB!" push "files\start-select-helper.sh" /sdcard/SelectBrightness/start-select-helper.sh >nul 2>&1
"!ADB!" shell sh /data/local/tmp/sb_launch_helper.sh > "%TEMP%\sb_helper.txt" 2>&1
set "HELPER="
findstr /c:"helper running" "%TEMP%\sb_helper.txt" >nul && set "HELPER=OK"

echo  [6/7] Auto-restart after reboot...
set "AUTO="
if /i "%~1"=="/auto" set "AUTO=Y"
if /i "%~1"=="/noauto" set "AUTO=N"
if not defined AUTO (
  echo.
  echo      Android stops the Select helper on every reboot. Select Brightness can
  echo      restart it by itself, but that needs two things:
  echo        - ADB stays reachable on port 5555 at every boot. Other devices on the
  echo          same Wi-Fi could TRY to connect, but each new device must be approved
  echo          with an "Allow USB debugging?" prompt on the handheld.
  echo        - USB debugging must stay ON.
  echo      Say N to keep restarting it yourself after reboots instead.
  echo.
  choice /c YN /m "     Turn on auto-restart"
  if errorlevel 2 (set "AUTO=N") else (set "AUTO=Y")
)
set "AUTOOK="
if /i "!AUTO!"=="Y" call :autorestart

echo  [7/7] Checking...
if "!RESULT!"=="OK" (
  echo.
  echo  ==========================================================
  echo    Done. Unplug if you like and try it:
  echo    - hold SELECT + tap VOLUME  = brightness 10%% per tap
  echo    - hold SELECT + hold VOLUME = brightness glides up/down
  echo    - VOLUME on its own         = volume, shown in the same bar
  echo  ==========================================================
  if "!HELPER!"=="OK" (
    echo.
    echo    Select helper is running: the home screen and frontends will
    echo    no longer see SELECT while you use SELECT + VOLUME.
    echo.
    if "!AUTOOK!"=="OK" (
      echo    Auto-restart is ON: the helper comes back by itself about
      echo    15 seconds after the handheld finishes starting up.
      echo.
      echo    If it ever doesn't, restart it from the handheld:
    ) else (
      echo    AFTER EVERY REBOOT, restart it once from the handheld:
    )
    echo      Settings ^> Handheld Settings ^> Advanced ^> Run script as Root
    echo      ^> Select a script ^> SelectBrightness ^> start-select-helper.sh ^> Run
    echo    or just run "Start Helper.bat" again with the handheld plugged in.
  ) else (
    echo.
    echo    [*] The Select helper did not start. Brightness and volume still
    echo        work, but SELECT will also reach the frontend as normal.
    type "%TEMP%\sb_helper.txt"
  )
) else (
  echo  [X] !RESULT!
  echo      Try running Install.bat again. If it keeps failing, open
  echo      Settings ^> Accessibility on the handheld and turn on "Select Brightness".
)
goto :end

:autorestart
"!ADB!" shell setprop persist.adb.tcp.port 5555 >nul 2>&1
"!ADB!" tcpip 5555 >nul 2>&1
timeout /t 4 /nobreak >nul
"!ADB!" wait-for-device >nul 2>&1
timeout /t 2 /nobreak >nul
"!ADB!" shell "rm -f /sdcard/Android/data/io.github.selectbrightness/files/selfstart.txt; am broadcast -a io.github.selectbrightness.SELF_START -n io.github.selectbrightness/.SelfStartReceiver" >nul 2>&1
echo.
echo      ^>^>^> LOOK AT THE HANDHELD: if it asks "Allow USB debugging?",
echo          tick "Always allow from this computer" and tap Allow.
echo          (This approves the Select Brightness app itself.)
echo.
set /a W=0
:autowait
set "SS="
"!ADB!" shell cat /sdcard/Android/data/io.github.selectbrightness/files/selfstart.txt > "%TEMP%\sb_ss.txt" 2>nul
findstr /b /c:"OK" "%TEMP%\sb_ss.txt" >nul && set "AUTOOK=OK"
if "!AUTOOK!"=="OK" (
  echo        Auto-restart is set up.
  exit /b 0
)
findstr /b /c:"FAIL" "%TEMP%\sb_ss.txt" >nul && (
  echo  [*] Auto-restart could not be set up:
  type "%TEMP%\sb_ss.txt"
  echo      You can restart the helper after reboots with Handheld Settings or Start Helper.bat.
  exit /b 0
)
set /a W+=1
if !W! GEQ 150 (
  echo  [*] Timed out waiting for approval. Run Install.bat again to retry.
  exit /b 0
)
timeout /t 2 /nobreak >nul
goto :autowait

:findadb
if exist "%~dp0files\platform-tools\adb.exe" set "ADB=%~dp0files\platform-tools\adb.exe" & exit /b 0
for %%P in (adb.exe) do if not "%%~$PATH:P"=="" set "ADB=%%~$PATH:P" & exit /b 0
if exist "%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe" set "ADB=%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe" & exit /b 0
echo  ADB not found on this PC - downloading Google's platform-tools (about 7 MB)...
powershell -NoProfile -ExecutionPolicy Bypass -Command "$ProgressPreference='SilentlyContinue'; [Net.ServicePointManager]::SecurityProtocol='Tls12'; Invoke-WebRequest 'https://dl.google.com/android/repository/platform-tools-latest-windows.zip' -OutFile '%~dp0files\pt.zip'; Expand-Archive -Force '%~dp0files\pt.zip' '%~dp0files'; Remove-Item '%~dp0files\pt.zip'"
if exist "%~dp0files\platform-tools\adb.exe" set "ADB=%~dp0files\platform-tools\adb.exe"
exit /b 0

:end
echo.
pause
