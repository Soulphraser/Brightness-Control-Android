BRIGHTNESS CONTROL ANDROID v1.0
Made for the Retroid Pocket Classic (Android 14). May work on other
Android handhelds, but only the Retroid Pocket Classic was tested.
Full documentation: https://github.com/Soulphraser/Brightness-Control-Android

WHAT IT DOES
  Hold SELECT + tap VOLUME UP/DOWN   -> brightness 10% per tap
  Hold SELECT + hold VOLUME UP/DOWN  -> brightness glides smoothly
  VOLUME UP/DOWN on their own         -> media volume
  Both show one small bar at the top of the screen (yellow sun =
  brightness, blue speaker = volume) instead of Android's volume popup.
  While you use SELECT + VOLUME, your frontend/game never sees SELECT.

INSTALL (Windows)
  1. On the handheld: Settings > About > tap "Build number" 7 times,
     then Settings > System > Developer options > USB debugging = ON.
  2. Plug the handheld into the PC with a USB data cable.
  3. Double-click Install.bat and follow it. Tap "Allow" if the
     handheld asks "Allow USB debugging?".
     It asks whether to turn on AUTO-RESTART (see below).

THE FILES
  Install.bat       Installs/updates everything. Safe to run again.
  Start Helper.bat  Restarts the Select helper from the PC. Only needed
                    if you said No to auto-restart, or it stopped working.
  Uninstall.bat     Removes the app and helper, and turns the
                    auto-restart ADB port off again.

THE SELECT HELPER + AUTO-RESTART (please read)
  Android apps can block a button press but can't send one, so a small
  background helper replays SELECT when it should go through. Android
  stops it on every reboot.
  - Auto-restart ON: the app restarts it ~15 s after boot by talking to
    ADB on the handheld itself. This keeps ADB listening on network port
    5555 at every boot and needs USB debugging to stay on. Other devices
    on the same Wi-Fi could try to connect; each must be approved with an
    "Allow USB debugging?" prompt - never tap Allow if you didn't expect it.
  - Auto-restart OFF: after each reboot run "Start Helper.bat", or on the
    handheld: Settings > Handheld Settings > Advanced > Run script as Root
    > SelectBrightness > start-select-helper.sh > Run.
  Without the helper, brightness and volume still work; SELECT just
  passes through to the frontend as normal.

NOTES
  - The brightness shortcut turns auto-brightness off.
  - Volume keys control media volume. With the screen off, Android
    handles them as normal.
  - After a big firmware update, run Install.bat again.

Use at your own risk. This project was made with the help of AI (Claude).
