# Phantom for Android

The phone companion to [phantom](https://github.com/hassanaziz0012/phantom-editor), a command line tool that runs a YouTube channel. phantom keeps a content calendar in a Google Sheet; this app is for going through that sheet away from the desk: decide on ideas, pick clips, approve Shorts, edit written posts and see where each video stands.

Kotlin, Jetpack Compose, Material 3 Expressive. Android 13 or newer.

> Early days: the foundation (sign-in, sync, offline edits, updates) is in, and the screens are being built on top of it.

## How it works

- **No server.** The phone talks to Google Sheets directly, with your own Google account.
- **Works offline.** Screens read a copy of the sheet on the phone. Edits show at once, wait in a queue, and are sent when there's a connection.
- **Never overwrites work.** Before each write the app reads the tab again, finds the row by its content and checks the cell still holds what you saw. If it doesn't, you choose which value stays.
- **Updates itself** from this repo's releases: it checks when opened and twice a day, shows what's new, and one tap downloads and installs. An update must be Phantom, newer, and signed with the same key.

## Install

Download the APK from the [latest release](https://github.com/hassanaziz0012/phantom-android/releases/latest) and open it. Then sign in with Google and paste the link of your content calendar sheet.

The sign-in is registered to this app's signing key, so a copy you build yourself needs its own Google Cloud project: turn on the Sheets and Drive APIs and add an Android OAuth client with your package name and your key's SHA-1. No client ID goes in the code. [docs/SPEC.md](docs/SPEC.md) lists the tabs and columns the sheet needs.

## Build

JDK 21 and the Android SDK.

```sh
./gradlew testDebugUnitTest   # unit tests
./gradlew installDebug        # "Phantom debug", beside the real app
```

The debug app has a **Use sample data** button on its first screen: the whole app runs on a made-up sheet, without a Google account.

`./gradlew assembleRelease` signs with the key named in `keystore.properties` (not in the repo), or a debug key without it:

```properties
storeFile=/path/to/release.keystore
storePassword=...
keyAlias=...
keyPassword=...
```

## CI and releases

Every pull request and every push to master runs the tests and builds a release APK, attached to the [CI run](https://github.com/hassanaziz0012/phantom-android/actions/workflows/ci.yml).

A release is made on request: the **Run workflow** button of the [Release workflow](https://github.com/hassanaziz0012/phantom-android/actions/workflows/release.yml), or `scripts/release.sh --publish`. Both raise the version, add the notes to [CHANGELOG.md](CHANGELOG.md), tag, and publish the APK.

## Credits

The typeface is [Google Sans Flex](https://github.com/google/fonts/tree/main/ofl/googlesansflex), under the SIL Open Font License.
