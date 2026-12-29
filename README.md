# Pixel Watch Gallery

![Two watches showing a full-screen photo and the photo grid](.github/images/hero.png)

Carry your favorite photos on your wrist. Pick them on your phone and send the originals to your watch. They stay there, so you can browse them even when your phone is out of reach.

Designed for Pixel Watch 2, with an Android phone companion.

[**Download**](https://github.com/PhantomRunner/wear-os-gallery/releases) · [Get started](#get-started) · [Controls](#controls) · [Build](#build)

## On your watch

| Browse | Fit more | Zoom | Tidy up |
| :---: | :---: | :---: | :---: |
| <img src=".github/images/watch-grid.png" width="170" alt="Watch grid with two photos per row"> | <img src=".github/images/watch-dense.png" width="170" alt="Watch grid with three photos per row"> | <img src=".github/images/watch-zoom.png" width="170" alt="Enlarged photo on the watch"> | <img src=".github/images/watch-select.png" width="170" alt="Two photos selected on the watch, with a Delete button"> |
| Scroll the grid with a finger or the crown | Show one, two or three photos per row | Enlarge up to 3× and drag to look around | Select several photos and delete them together |

- **Works offline.** Photos are stored on the watch itself.
- **Original files.** JPEG, PNG and WebP arrive without being recompressed.
- **Made for the crown.** Turn it to change photos, or to zoom while a photo is enlarged.
- **Picks up where you left off.** The app reopens on the same photo or the same place in the grid.
- **Safe to clean up.** Deleting on the watch removes only the watch copy.
- **Updates itself.** Both apps get new versions from this repository's releases.

## Get started

You need a watch with Wear OS 3 or later, paired with a phone on Android 8 or later that has Google Play services.

### Install

1. Download the latest `mobile` and `wear` APKs from [Releases](https://github.com/PhantomRunner/wear-os-gallery/releases).
2. Enable debugging on both devices and connect them through [ADB](https://developer.android.com/tools/adb).
3. Install each app, replacing the serials with those from `adb devices -l` and the file names with yours:

```bash
adb devices -l
adb -s PHONE_SERIAL install -r mobile.apk
adb -s WATCH_SERIAL install -r wear.apk
```

If you have version 0.4, [uninstall it first](#updates). Later versions install over each other and keep your photos.

### Send your first photos

<img src=".github/images/phone.png" width="170" align="right" alt="Phone app with six photos ready to send">

1. Open Pixel Watch Gallery on both devices.
2. On your phone, tap **Add photos** and choose your favorites.
3. Tap **Send to Watch**. Nothing is sent until you do.
4. Keep the devices connected until each photo shows **Received**.

The photos are now in the watch gallery. If one couldn't be sent, retry it from the **Selected** tab.

<br clear="right">

## Controls

### Watch

| Action | Grid | Open photo |
| --- | --- | --- |
| Tap | Open the photo | Show or hide **Delete** |
| Double-tap | | Zoom in or out |
| Hold | Start selecting photos | |
| Swipe | Scroll | Change photo |
| Pinch | Change photos per row | Zoom |
| Turn the crown | Scroll | Change photo, or zoom while enlarged |

The grid button changes the number of photos per row with one tap, and **Select** starts a selection without holding. The crown goes around in a circle: after the last photo comes the first.

### Phone

- Tap a photo for its details, or hold it to select several to remove or retry.
- Pinch the grid or tap the grid button to change the photo size.
- **Sent → Clear history** removes delivery records and keeps your photos.

### Keyboard

`+` and `-` change the grid size on both devices. In an open photo on the watch they zoom, the arrows change the photo, Enter shows its actions, and Delete asks before removing it.

Motion is skipped when animations are turned off in system settings.

## Updates

Both apps update themselves from this repository's GitHub releases. Each checks when opened (at most every six hours) and once a day in the background on an unmetered network; the watch also waits for its charger. Downloads start automatically on unmetered networks and after a tap on metered ones. On the phone, the gear button opens Settings with the installed version and **Check for updates**; a manual check downloads a newer version even on a metered network.

The first update asks you to allow installs from Pixel Watch Gallery and to confirm. On Android 12 and later, following updates can install by themselves while the app is closed. If your watch has no screen for that permission, grant it once:

```bash
adb -s WATCH_SERIAL shell appops set com.pixelwatchgallery REQUEST_INSTALL_PACKAGES allow
```

A download is offered only if its digest, package name, version code and signing certificate match.

Google Play Protect may show its own screen before installing a build it hasn't seen, including during a background update.

Android never updates an app across signing keys. An app signed with a different key has to be uninstalled first, which also removes its photos and history, so keep one key for every release. Version 0.4 used a key that no longer exists: uninstall it from both devices before installing a newer version.

## Build

Requires JDK 17 or 21 and Android SDK 36.

```bash
./gradlew :mobile:assembleOptimized :wear:assembleOptimized
```

The APKs appear in `mobile/build/outputs/apk/optimized/` and `wear/build/outputs/apk/optimized/`. For debug builds, replace `assembleOptimized` with `assembleDebug`. To run the unit tests, use `./gradlew testDebugUnitTest`.

Sign both apps with the same key: the watch accepts photos only from a phone app signed like itself.

| Module | Contents |
| --- | --- |
| `wear` | Watch gallery, photo viewer and receiver |
| `mobile` | Phone app for choosing and sending photos |
| `shared` | Transfer protocol, photo storage, grid gestures and updater |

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
