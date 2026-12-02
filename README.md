# MotoDash

MotoDash is an Android dashboard app with a WebView interface and native Kotlin services for GPS and Bluetooth Low Energy (BLE).

## Requirements

- Android 12 (API 31) or newer
- JDK 17
- Android SDK Platform 34
- Gradle 8.9

## Build an APK on Linux

The repository uses Gradle 8.9. A Gradle Wrapper is not included in this starter archive, so install Gradle 8.9 and Android SDK first.

From this folder, run:

```bash
gradle --version
gradle :app:assembleDebug
```

The debug APK is created at:

`app/build/outputs/apk/debug/app-debug.apk`

## Build an APK with GitHub Actions

1. Upload this project to a GitHub repository on the `main` branch.
2. Open the repository's **Actions** tab.
3. Select **Build MotoDash APK**.
4. Wait for the workflow to finish successfully.
5. Open the completed workflow run and download **MotoDash-debug-apk** under Artifacts.

Every push to `main` also starts a build automatically.

## Create a GitHub Release

After pushing the project, create and push a version tag:

```bash
git tag v1.0.0
git push origin v1.0.0
```

GitHub Actions builds the APK and attaches it to the GitHub Release for that tag.

## Notes

- `minSdk` is 31 (Android 12).
- The generated APK is a **debug APK**, suitable for testing. For public distribution, create and securely store a release signing key before producing a signed release APK.
- Do not commit passwords, API keys, signing keys, or `local.properties`.
- The ESP32 `.ino` firmware is a separate build target and is not included in this Android APK build.
