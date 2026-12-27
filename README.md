# Pixel Watch Gallery

A personal photo gallery for Pixel Watch 2 with an Android phone companion. Manually send original JPEG, PNG, and WebP photos, then browse and delete watch copies offline.

## Build

Requires JDK 17 and Android SDK 36.

```bash
./gradlew :mobile:assembleOptimized :wear:assembleOptimized
```

For debug builds, replace `assembleOptimized` with `assembleDebug`.

## Install

Enable debugging and connect your phone and watch through ADB.

```bash
adb devices -l
adb -s PHONE_SERIAL install -r mobile/build/outputs/apk/optimized/mobile-optimized.apk
adb -s WATCH_SERIAL install -r wear/build/outputs/apk/optimized/wear-optimized.apk
```

Replace the serial placeholders with your devices from `adb devices -l`. Build both apps with the same signing key. Updates using `install -r` keep existing app data.

## Updates

Both apps update themselves from this repository's GitHub releases. Each checks when opened (at most every six hours) and once a day in the background on an unmetered network; the watch also waits for its charger. Downloads start automatically on unmetered networks and after a tap on metered ones.

The first update asks you to allow installs from Pixel Watch Gallery and to confirm. On Android 12 and later, following updates can install by themselves while the app is closed. If your watch has no screen for that permission, grant it once:

```bash
adb -s WATCH_SERIAL shell appops set com.pixelwatchgallery REQUEST_INSTALL_PACKAGES allow
```

A download is offered only if its digest, package name, version code and signing certificate match.

Google Play Protect may show its own screen before installing a build it hasn't seen, including during a background update.

Android never updates an app across signing keys. An app signed with a different key has to be uninstalled first, which also removes its photos and history, so keep one key for every release. Version 0.4 used a key that no longer exists: uninstall it from both devices before installing a newer version.

## Releasing

Every push of app code to `main` publishes the next version: GitHub Actions runs the unit tests, builds both apps, signs them, checks the signatures and creates the release. Installed apps then update to it. Changes only to tests, documentation or workflows publish nothing.

The version is `appVersion` from `build.gradle.kts` plus a number that rises by itself: 0.6.0, 0.6.1, 0.6.2. For a bigger step, change `appVersion` to `0.7`, and the next release is 0.7.0. Release notes come from commit subjects such as `(feat) add photo zoom`.

Pushes to other branches build the same signed APKs without publishing them. They are attached to the run on the **Actions** page.

The permanent key lives outside the repository, in `~/.android/pixel-watch-gallery/`: `release.jks` and `signing.properties` (`storeFile`, `keyAlias`, `password`). Back up the whole folder. Without it, local builds use the machine's debug key, and installed apps refuse them. `signing-certificate.sha256` holds the fingerprint of the key; a release signed with any other key stops.

GitHub needs the key once, under **Settings → Secrets and variables → Actions**:

| Secret | PowerShell command that copies its value |
| --- | --- |
| `KEYSTORE_BASE64` | `[Convert]::ToBase64String([IO.File]::ReadAllBytes("$HOME\.android\pixel-watch-gallery\release.jks")) \| Set-Clipboard` |
| `KEYSTORE_PASSWORD` | `(Get-Content "$HOME\.android\pixel-watch-gallery\signing.properties") -match '^password=' -replace '^password=' \| Set-Clipboard` |

## Use

1. Open both apps.
2. Select photos on your phone and tap **Send to Watch**.
3. Wait for confirmation, then open the watch gallery.
4. Tap a photo to view it, swipe to browse, or choose **Delete** to remove only the watch copy.

Pinch the grid on either device to show more or fewer photos per row; the grid button does the same with one tap.

On the watch, pinch or double-tap a photo to zoom and drag to pan. Turn the crown to cycle through photos, wrapping at either end. While a photo is enlarged, the crown zooms instead. Hold a photo in the grid, or tap **Select**, to delete several.

On your phone, tap a photo for its details or hold it to select several to remove or retry. **Sent → Clear history** removes delivery records while keeping your photos.

With a keyboard: `+` and `-` change the grid size or zoom, arrows change the photo, Enter shows its actions, and Delete asks before removing it. Motion is skipped when animations are turned off in system settings.
