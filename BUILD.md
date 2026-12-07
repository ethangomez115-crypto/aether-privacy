# Building ÆTHER PRIVACY

The sources are plain Android framework Java (`android.app.Activity`, no AndroidX, no
third-party libraries), so the same code builds in three different ways.

| Way | Needs | Output |
| --- | --- | --- |
| Android Studio | Android Studio Ladybug or newer | `build/outputs/apk/debug/app-debug.apk` |
| Gradle CLI | JDK 17 + Gradle 8.9+ | `build/outputs/apk/debug/app-debug.apk` |
| `build-apk.sh` | the on-phone toolchain | `build/app.apk` |

---

## 1. Android Studio

1. `File > Open` and pick this folder (`aether-privacy`).
2. Android Studio reads `settings.gradle.kts` and `build.gradle.kts`. The root project *is*
   the app module, so no `:app` subfolder exists.
3. Let it sync. `compileSdk = 36`, `minSdk = 31`, `targetSdk = 36`.
4. `Build > Build App Bundle(s) / APK(s) > Build APK(s)`.

The manifest used by Gradle is `androidstudio/AndroidManifest.xml` (it has no `package`
attribute — `namespace` in `build.gradle.kts` supplies it). Keep it in sync with the root
`AndroidManifest.xml` used by the on-phone build.

## 2. Gradle command line

```bash
cd aether-privacy
gradle assembleDebug          # or: ./gradlew assembleDebug after generating the wrapper
```

If you want a Gradle wrapper in this repository:

```bash
gradle wrapper --gradle-version 8.11.1
```

That creates `gradlew`, `gradlew.bat`, `gradle/wrapper/gradle-wrapper.jar` and
`gradle/wrapper/gradle-wrapper.properties`. Commit them if you want GitHub Actions to use
`./gradlew`; the shipped workflow installs Gradle itself, so the wrapper is optional.

Install on a connected phone:

```bash
adb install -r build/outputs/apk/debug/app-debug.apk
```

## 3. On-phone build without Gradle

Buddy's Linux image carries `javac`, `d8`, `aapt2`, `apksigner` and `android.jar`:

```bash
bash /root/.buddy/work/.claude/skills/android-app/build-apk.sh \
  /root/.buddy/work/aether-privacy
# -> /root/.buddy/work/aether-privacy/build/app.apk
```

Version code and name come from `app.properties`.

---

## GitHub Actions

`ci/build.yml` (copy it to `.github/workflows/build.yml` to activate it — GitHub rejects
workflow files pushed by an OAuth app without the `workflow` scope) runs on every push to
`main`/`master`, on pull requests and on manual dispatch:

1. Ubuntu runner, JDK 17 (Temurin), Android SDK platform 36, Gradle 8.11.1.
2. `gradle assembleDebug`.
3. Uploads `aether-privacy-debug` as a workflow artifact (30 days).

Grab the APK from the run's *Artifacts* section.

## Checks before shipping

```bash
aapt2 dump badging build/app.apk        # package, versions, permissions
aapt2 dump resources build/app.apk      # strings, style, drawables
apksigner verify --print-certs build/app.apk
```

The app is framework-only, so there is nothing to resolve and no dependency to update.
