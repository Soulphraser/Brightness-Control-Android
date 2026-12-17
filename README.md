# Brightness Control Android

**Hold SELECT + press VOLUME to change the screen brightness** on Android handhelds — with one clean on-screen bar for both brightness and volume.

Made for (and tested on) the **Retroid Pocket Classic** (Android 14). It may work on other Android devices whose controller reports a normal Select button, but nothing else has been tested.

<p align="center">
  <img src="screenshots/brightness-bar.png" width="32%" alt="Brightness bar (yellow) while holding Select + Volume Up">
  <img src="screenshots/volume-bar.png" width="32%" alt="Volume bar (blue) when pressing Volume on its own">
  <img src="screenshots/in-frontend.png" width="32%" alt="Volume bar over a frontend">
</p>

## Features

| Buttons | What happens |
|---|---|
| Hold **SELECT** + tap **VOLUME UP / DOWN** | Brightness moves 10% per tap (snaps to 10%, 20%, 30%…) |
| Hold **SELECT** + hold **VOLUME UP / DOWN** | Brightness glides smoothly until you let go |
| **VOLUME UP / DOWN** on their own | Media volume, shown in the same bar (hold to keep going) |

- One small bar at the top of the screen: **yellow with a sun** for brightness, **blue with a speaker** for volume. Android's own volume popup no longer appears.
- Brightness steps follow Android's own brightness-slider curve, so every step feels even.
- **SELECT doesn't leak through.** While you use SELECT + VOLUME, your home screen, frontend or game never sees the SELECT press. A normal SELECT tap still works everywhere, and SELECT + another button (e.g. RetroArch SELECT + START hotkeys) still works as usual.
- Optional **auto-restart** so everything keeps working after a reboot (see [Auto-restart](#auto-restart-after-reboot-optional)).

## Download

Download **[`Brightness-Control-Android-v1.0.zip`](download/Brightness-Control-Android-v1.0.zip?raw=true)** (also on the [Releases page](../../releases)) and unzip it on a Windows PC.

## Install (Windows)

1. **Turn on USB debugging** on the handheld:
   - Settings → About → tap **Build number** 7 times
   - Settings → System → Developer options → **USB debugging** = ON
2. **Plug the handheld into your PC** with a USB cable that carries data.
3. **Double-click `Install.bat`** and follow what it says.
4. If the handheld asks **"Allow USB debugging?"**, tick **Always allow from this computer** and tap **Allow**.
5. The installer asks whether to turn on **auto-restart** — read the section below and choose **Y** or **N**.

That's it. If your PC doesn't have Android's ADB tools, the installer downloads Google's official platform-tools automatically. Upgrading later? Just run `Install.bat` again — it updates in place.

### What's in the download

| File | What it's for |
|---|---|
| **`Install.bat`** | Installs or updates everything: the app, its permissions, its accessibility service, the Select helper, and (if you choose) auto-restart. Safe to run again any time — it's also the fix for "it stopped working after a firmware update". |
| **`Start Helper.bat`** | Restarts the Select helper from the PC. You **only** need it if you said **No** to auto-restart (after each reboot), or if auto-restart ever stops working. Running `Install.bat` again does the same thing and more. |
| **`Uninstall.bat`** | Removes the app and the helper, puts the volume keys back to normal, and turns the auto-restart ADB port off again. Other accessibility services (e.g. Retroid's Game Assistant) are left alone. |
| `files/` | The app (`SelectBrightness.apk`) and the small shell scripts the installer copies to the handheld. |

## Uninstall

Plug the handheld in (USB debugging on) and double-click **`Uninstall.bat`**.

To also forget the app's approved ADB key: Developer options → **Revoke USB debugging authorizations** (this also forgets your PC, which will just ask again next time).

## The Select helper

Android apps can *block* a button press but can't *send* one. To hide SELECT during SELECT + VOLUME and still let a normal SELECT tap through, the app holds SELECT back for a moment and, when it should go through, asks a small **helper** to replay it.

- The helper is started by the installer with ADB-level (shell) permissions using Android's `app_process`.
- It listens only on `127.0.0.1` (inside the handheld), only accepts requests from the Brightness Control app (checked by Android user ID), and only replays gamepad / d-pad buttons.
- A SELECT tap on its own reaches the frontend when you *release* it (a fraction of a second later than normal). Holding SELECT alone for more than ~0.6 s, or pressing another button with it, passes it through right away.
- **Android stops the helper on every reboot.** Without it, brightness and volume still work — SELECT just passes through to the frontend as normal.

### Auto-restart after reboot (optional)

If you choose **Y** during install, the app restarts the helper by itself about 15 seconds after each boot. It does that by talking to ADB on the handheld itself. To make this possible:

- The installer sets **`persist.adb.tcp.port=5555`**, so **ADB listens on network port 5555 at every boot.**
- **USB debugging must stay ON.**
- The app gets its own ADB key, which you approve once ("Always allow from this computer"). It only ever uses it to run the helper's start script.

If you choose **N**, nothing changes on the network side. After each reboot, start the helper yourself with **`Start Helper.bat`**, or on the handheld (no PC needed, Retroid devices):
Settings → Handheld Settings → Advanced → **Run script as Root** → Select a script → `SelectBrightness` → `start-select-helper.sh` → Run.

## ⚠️ Disclaimer — what this changes on your device

Please read this before installing. In short: it's safe to use, but it does change some things you should know about.

- **Accessibility service.** The app turns on an accessibility service named **Select Brightness**. That's how it sees button presses. It only looks at **key presses** (not the screen, not text) and uses them only for SELECT, VOLUME UP and VOLUME DOWN.
- **Volume keys are taken over.** While the service is on, VOLUME UP/DOWN always change **media** volume through the app's bar, and Android's volume popup doesn't appear. With the screen off, Android handles the volume keys itself as usual.
- **Auto-brightness gets turned off** when you use the brightness shortcut (otherwise it would fight the level you set).
- **"Modify system settings" permission** is granted to the app so it can set brightness.
- **"Internet" permission** is used **only** to talk to its own helper and (with auto-restart) to ADB, both on `127.0.0.1` inside the handheld. The app never connects to anything outside the device and collects no data.
- **A background helper runs with ADB (shell) rights** to replay SELECT (see above).
- **With auto-restart ON, ADB stays reachable on port 5555 at every boot, and USB debugging must stay ON.** Other devices on the same Wi-Fi network could *try* to connect to it. They can't get in unless you approve them on the handheld — **never tap "Allow" on an "Allow USB debugging?" prompt you didn't expect.** Say **N** to auto-restart if you'd rather not have this; `Uninstall.bat` turns it off again.
- **The installer downloads Google's ADB tools** (platform-tools) from `dl.google.com` if your PC doesn't have them.
- Tested **only on the Retroid Pocket Classic** (Android 14, stock firmware). Other devices may behave differently.
- **No warranty. Use at your own risk.**

## Building from source

The app is plain Java with no Gradle and no dependencies. See [`app/build.sh`](app/build.sh) (uses `aapt`, `javac`, `dx`/`d8`, `zipalign`, `apksigner` and an Android platform `android.jar`).

| File | Purpose |
|---|---|
| `BrightnessService.java` | Accessibility service: button handling, brightness/volume, the on-screen bar, holding back SELECT |
| `HelperLink.java` | Connection from the app to the helper (127.0.0.1) |
| `Helper.java` | The helper process (run via `app_process`) that replays button presses |
| `AdbSelfStart.java` | Minimal on-device ADB client used by auto-restart |
| `SelfStartReceiver.java` | Triggers auto-restart at boot and during install |

## License

[MIT](LICENSE) — free to use, modify and share. Provided as-is, without warranty.

---

### 🤖 Made with AI

This project — the Android app, the helper, the installer scripts and this README — was made using AI (**Claude by Anthropic**), directed and tested on real hardware by the project owner. Review the code yourself if you're unsure about anything, and use it at your own risk.
