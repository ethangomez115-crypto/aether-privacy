# ÆTHER PRIVACY

**Your screen. Your privacy. Your control.**

An intelligent, tilt-responsive privacy display for Android 12+. The screen fades to black as
the phone turns away from you and returns smoothly when you turn it back — a software
approximation of a hardware privacy panel, running entirely on the device.

> **Software privacy, not hardware.** Samsung's Privacy Display narrows the physical viewing
> angle of the OLED panel. No Android app can do that. ÆTHER uses a calibrated black overlay
> that fades in as the device tilts away. It reliably defeats shoulder-surfing glances, but it
> is not a hardware privacy filter and cannot stop someone looking at the screen from an angle
> while the phone is held still.

---

## 1. What it does

- **Tilt engine** — rotation vector sensor (accelerometer fallback), calibrated neutral pose,
  exponential interpolation with a time constant you control. No black flashes, no flicker.
- **Floating shield** — `SYSTEM_ALERT_WINDOW` view above other apps. Transparent black, only
  its alpha changes, `FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCHABLE`: touches and the keyboard go
  straight through.
- **Default response** — exactly the requested curve:

  | Tilt | Darkness |
  |-----:|---------:|
  | 0°   | 0%       |
  | 15°  | 15%      |
  | 30°  | 50%      |
  | 45°  | 85%      |
  | 60°  | 100%     |

- **Smart modes** — Standard, Maximum, Automatic (adaptive blend) and Custom, switchable from
  the dashboard or Settings.
- **Face privacy (optional)** — front camera frames are reduced to a 320 px grey bitmap and run
  through Android's built-in face detector on a background thread; a shrinking, off-centre or
  missing face raises the overlay, with an exponential filter, a grace period and hysteresis.
  Frames are never stored, never uploaded and never used to identify anyone; the camera closes
  the moment the shield stops. Off by default — the tilt shield works without it.
- **Calibration** — averaged neutral-pose capture, stored locally (reference quaternion /
  pitch-roll plus sensor type and timestamp). Optional automatic recalibration on screen wake.
- **Dashboard** — large dial with live intensity, on/off, current tilt angle, roll level,
  sensor type, privacy mode and permission status.
- **Settings** — sensitivity, maximum darkness, activation angle, full-darkness angle,
  smoothness, four curve anchors, preferred viewing angle offset, startup behaviour,
  light/dark theme, permission shortcuts with battery guidance.
- **Battery** — one sensor listener shared by dashboard and service, 50 Hz sampling, alpha
  updates skipped below 0.4 % change, sensors unregistered while the screen is off.
- **Privacy** — no INTERNET permission at all, no analytics, no ads, no accounts, no tracking.

## 2. Project layout

```
aether-privacy/
├── AndroidManifest.xml            # on-device build manifest (package attribute)
├── app.properties                 # versionCode / versionName / minSdk
├── androidstudio/AndroidManifest.xml  # AGP copy without package attribute
├── build.gradle.kts               # Android Studio / Gradle config
├── settings.gradle.kts
├── gradle.properties
├── java/com/buddyapps/aetherprivacy/
│   ├── MainActivity.java          # dashboard
│   ├── SettingsActivity.java      # advanced settings, modes, calibration, access
│   ├── PrivacyService.java        # foreground service + overlay + notification
│   ├── TiltEngine.java            # sensors, calibration, smoothing, curve input
│   ├── Prefs.java                 # preferences + response curve + smart modes
│   ├── ShieldDialView.java        # hero dial (custom drawn)
│   ├── LevelView.java             # live roll level
│   ├── CurvePreviewView.java      # response curve graph
│   ├── Theme.java                 # palette, insets, window styling
│   ├── Ui.java                    # glass cards, pills, labels
│   ├── AetherApp.java             # crash handler: writes and displays any failure
│   ├── CrashActivity.java         # readable crash screen with Copy / Share
│   └── BootReceiver.java          # restore after reboot / update
├── res/drawable/                  # launcher + notification icons
├── res/values/                    # strings, theme
├── ci/build.yml                   # GitHub Actions recipe: assembleDebug + APK artifact
├── BUILD.md                       # Android Studio / Gradle / on-phone build
├── INSTALLATION.md                # install, first run, battery, uninstall
├── LICENSE                        # MIT
└── build/app.apk                  # signed debug APK
```

## 3. Build

### On the phone (what produced the APK)

```bash
bash ~/.buddy/work/.claude/skills/android-app/build-apk.sh ~/.buddy/work/aether-privacy
# -> build/app.apk
```

The on-device toolchain has no Gradle and no Kotlin compiler; the app is plain Java 8 against
the Android framework, which is why the source language is Java rather than Kotlin. It uses no
AndroidX and no external libraries. The behaviour and APIs are the same as the Kotlin design;
the Gradle files above let you open the same code in Android Studio.

### Android Studio

1. Open the `aether-privacy` folder (requires JDK 17+, Gradle 8.9+, AGP 8.7).
2. Let the project sync and build the `debug` variant. The Gradle project is configured to read
   `java/`, `res/` and `androidstudio/AndroidManifest.xml`.

Full details, including the Gradle CLI and GitHub Actions, are in **BUILD.md**.

**Download:** the signed APK is attached to the [v1.4 release](https://github.com/ethangomez115-crypto/aether-privacy/releases/tag/v1.4).
The GitHub CLI token used to publish this repo lacked the `workflow` scope, so the Actions
file lives in `ci/build.yml`; copy it to `.github/workflows/build.yml` in the web editor (or
grant that scope) to enable the CI build. The same file is already active in the local source
archive.

## 4. Install and first run

1. Install `build/app.apk` (or an updated version; the same signing key is used).
2. Open **ÆTHER PRIVACY**.
3. Grant **Display over other apps** from the ACCESS card on the dashboard (or Settings ›
   Apps › Special access › Display over other apps).
4. Tap the dial. Grant notifications if asked.
5. Hold the phone the way you normally do while tapping the dial, or press **Recalibrate**.
6. Open any app and tilt the phone away — the shield follows. Tilt back and it clears.

The shield hides itself while ÆTHER's own screens are open, so the dial and settings stay
readable. It reappears as soon as you leave the app.

### Battery

Set ÆTHER to **Unrestricted** (Settings › Battery › Background usage limits) and keep it out of
Samsung's *Deep sleeping apps*. The permission row in the app opens the right screen.

## 5. How the engine works

1. **Orientation** — the rotation vector is converted to a rotation matrix; the screen normal
   (`R · (0,0,1)`) is compared with the calibrated normal. The angle between them is the tilt.
   The accelerometer fallback uses pitch/roll deviation from the calibrated pose.
2. **Calibration** — after a short settle delay, 12 samples are averaged (quaternion normals
   are hemisphere-aligned) and persisted. The preferred viewing angle offset shifts the
   neutral pose by −15…+15°.
3. **Smoothing** — `alpha = 1 − exp(−dt/τ)` with `τ = 45 ms + smoothness × 550 ms`. Output is
   continuous; the overlay only receives alpha changes, never a layout pass.
4. **Curve** — piecewise-linear through five anchors at 0 / 25 / 50 / 75 / 100 % of the active
   range, so the defaults reproduce the requested curve exactly while remaining customisable.
5. **Modes** —
   - *Standard*: 15 / 50 / 85 / 100 at 15 / 30 / 45 / 60°.
   - *Maximum*: reaches full darkness at 45° (30 / 70 / 95 / 100).
   - *Automatic*: blends the gentle and aggressive curves with tilt — soft near the neutral
     pose, hard beyond 30°.
   - *Custom*: the sliders: sensitivity, max darkness, activation angle, full-darkness angle
     and the four curve anchors.

## 6. Permissions, and only these

| Permission | Why |
|---|---|
| `SYSTEM_ALERT_WINDOW` | Draws the transparent shield above other apps. |
| `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_SPECIAL_USE` | Keeps the shield alive while you use other apps, with an ongoing notification. |
| `FOREGROUND_SERVICE_CAMERA` + `CAMERA` | Optional face privacy: front camera used only while you enable it and the shield runs. |
| `POST_NOTIFICATIONS` | Shows that ongoing notification with Calibrate / Turn off. |
| `RECEIVE_BOOT_COMPLETED` | Optional: restore the shield after a reboot. |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Opens the battery-optimisation screen; the app never changes it silently. |

No internet permission is declared. Nothing leaves the phone.

## 7. Diagnostics

If anything throws, the app no longer disappears silently: a plain fallback screen shows the
exception and the stack trace with **Copy**, **Share** and **Close** buttons, and the same text
is written to `Android/data/com.buddyapps.aetherprivacy/files/last-crash.txt`. Send that text
and the failure is traceable without a computer or `adb`.

Sensor registration, window styling and the dashboard's engine attach are also individually
guarded, so a device that refuses one of them degrades (no scratch readings / default system
bars) instead of crashing.

## 8. Testing checklist

Verified so far:

- Clean compile and signed APK; `aapt2 dump badging` reports package
  `com.buddyapps.aetherprivacy`, versionCode 5 / version 1.4, minSdk 31, targetSdk 36.
- Versions 1.1–1.3 installed on the Samsung Galaxy A06 5G; 1.3 opens and the tilt sensor
  reports live readings.
- Rotation-vector and accelerometer code paths compile and are selected at runtime with
  graceful `KIND_NONE` fallback; the dashboard and notification report a missing sensor.
- Overlay flags: non-touchable, non-focusable, full-screen, alpha-only updates.
- Screen-off receiver releases the sensor and hides the overlay; screen-on reacquires it and
  optionally recalibrates.
- Service stop path removes the view, releases the sensor and the notification.
- Boot receiver checks the preference and the overlay permission before starting.
- Settings persist and apply live to a running shield (preference listener → remap → notify).

Pending on the device (the last test session lost the phone link):

1. Open the app: dashboard renders, shield toggles, no crash. If it does fail, the crash screen
   now carries the exact trace.
2. Tilt a few degrees at a time: darkness should follow the curve with no jumps.
3. Tap and scroll in another app with the shield at 100 %: everything must still respond.
4. Open the keyboard with the shield active: typing must be unaffected.
5. Lock and unlock: the shield returns, calibration refreshes if enabled.
6. Switch apps, open Settings, rotate: no flashes, no stuck overlay.
7. Tap **Preview shield**: the screen dims to 55 % for ~2.6 s even with the shield off — proof
   the layer is really drawn (this is the check for "shield on but no dimming").
8. Enable face privacy, look at the phone, then move back ~60 cm: darkness should rise
   smoothly; come back and it should clear without flicker. Turn it off: camera indicator
   goes away immediately.

## 9. Known limits

- Software only, as explained above; it cannot narrow the panel's viewing angle.
- The notification shade, system dialogs and the lock screen sit above `TYPE_APPLICATION_OVERLAY`.
- Some secure (DRM) video surfaces may render above third-party overlays depending on the device.
- Aggressive OEM battery managers can kill the service; use the Unrestricted setting.
- Rotation-vector calibration is pose-based: if you hand the phone to someone in a different
  pose, recalibrate (or rely on wake recalibration).

## 10. Privacy statement

ÆTHER PRIVACY collects nothing. There is no network code, no analytics SDK, no advertising,
no account, no cloud and no subscription. Calibration and settings live in the app's private
`SharedPreferences` and are removed when you uninstall.

---

Version 1.4 · `com.buddyapps.aetherprivacy` · minSdk 31 (Android 12) · targetSdk 36

---

## Changelog

- **1.4** — optional front-camera face privacy (camera2 + android.media.FaceDetector, fully
  on-device), face card on the dashboard, preview-shield button, alpha-only overlay (no
  visibility toggling, so nothing can stick hidden). Android Gradle plugin 8.9.2 for
  compileSdk 36, so the GitHub Actions job matches the toolchain CI supports.
- **1.3** — token-based UI hiding (no counter drift), preview action, shield errors reported
  as a toast instead of a silent failure.
- **1.2** — crash screen with Copy / Share (AetherApp + CrashActivity), guarded sensor
  registration, guarded window styling, guarded dashboard engine attach. GitHub Actions
  workflow, BUILD.md, INSTALLATION.md, LICENSE.
- **1.1** — settings screen, four smart modes, response-curve editor, calibration storage,
  wake recalibration, boot restore, light theme.
- **1.0** — first working tilt engine, overlay service and dashboard.
