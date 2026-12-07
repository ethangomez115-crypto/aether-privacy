# Installing ÆTHER PRIVACY

Package: `com.buddyapps.aetherprivacy` · Android 12 (API 31) or newer · no root, no account,
no internet permission.

## From the APK

1. Download `AetherPrivacy-1.4.apk` from
   https://github.com/ethangomez115-crypto/aether-privacy/releases/tag/v1.4 (or copy
   `aether-privacy-1.4.apk` to the phone over USB).
2. Tap the file in **My Files > Downloads**.
3. If Android asks, allow *Install unknown apps* for the file manager you used, then tap
   **Install** / **Update**.
4. Open **ÆTHER PRIVACY** from the app drawer.

Updating keeps your settings and calibration: the signature is unchanged.

## First run

1. **Access card** – tap *Display over other apps* and allow it. Without this the shield
   cannot be drawn, nothing else works.
2. **Notifications** – allow them so the shield can show its persistent notification with
   *Calibrate* and *Turn off*. Android 13+ asks once.
3. **Battery optimisation** – tap the row and choose *Unrestricted* so the shield survives
   deep sleep. Optional but recommended.
4. Hold the phone the way you normally read, then tap **Recalibrate** (long-press the big
   dial does the same). That pose becomes 0°.
5. Tap the big dial: **PROTECTION ON**. Switch to another app and tilt the phone away from
   you — the screen dims progressively. Tilt back and it clears.

## Notes

- The layer is `TYPE_APPLICATION_OVERLAY` with `FLAG_NOT_TOUCHABLE` and
  `FLAG_NOT_FOCUSABLE`: every touch and the keyboard reach the app underneath.
- The shield hides itself while an ÆTHER PRIVACY screen is open, and it releases the
  sensor while the screen is off.
- Turning the shield off from the notification stops the foreground service; nothing runs
  in the background afterwards.
- If the app ever fails to start you now get a readable crash screen with **Copy** and
  **Share**; the same text is written to
  `Android/data/com.buddyapps.aetherprivacy/files/last-crash.txt`.

## Uninstall

Long-press the icon > *Uninstall*. Turn the shield off first if it is active, so the overlay
and its notification disappear immediately.
