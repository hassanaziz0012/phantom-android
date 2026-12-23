# Phantom for Android

Reviews the content calendar sheet of the `phantom` CLI. Read `docs/SPEC.md` first: product decisions, sheet columns, safe-write rules.

## Commands
- Gradle only through the lock (low-RAM machine): `flock ~/.cache/phantom-android-gradle.lock ./gradlew testDebugUnitTest assembleDebug`
- On the phone: `adb -s SERIAL install -r app/build/outputs/apk/debug/app-debug.apk`. The debug app is `me.hassandev.phantom.debug`; Setup > "Use sample data" runs it on a made-up sheet through the real queue and cache. Never use an emulator.
- The phone is in daily use, so test off its screen: `scrcpy --no-window --no-audio --no-control --new-display=1080x2424/420 --record=FILE`, then `am start --display ID`, `screencap -d`, `input -d ID tap`. Don't use `uiautomator dump`: it reads whatever the user has open. The display goes black when idle; restart it.
- A PNG of any screen on the sample sheet, without a phone: `scripts/screenshot.sh --help`.
- Release, only when the user asks: `scripts/release.sh --publish --bump minor --notes "..."`, or the Release workflow's button. `--help` lists the options.

## Map (`app/src/main/java/me/hassandev/phantom`)
- `PhantomApp.kt`: `AppContainer`, reached as `context.container`.
- `data/PhantomRepository.kt`: the only thing screens read and write. `EditBuilder` turns its writes into cell changes, `SheetRepository` is the real one, `data/fake/` has the fake one and the sample sheet.
- `data/model/`: typed rows, tab and column names. `data/sheet/`: Sheets REST client, header-based parsing. `data/edit/`: `EditRules` (row matching, conflicts, merging; pure) and `EditQueue`. `data/db/`: Room.
- `sync/`: `SheetSync` is the only code that reads or writes the sheet; workers; `NewItems` turns a background sync into notifications.
- `auth/`: Google sign-in and tokens. `update/`: GitHub releases and the installer.
- `ui/shorts/video/`: plays Shorts from Drive. `DriveHttp` alone adds the token, and only for Google's API host; `ShortVideos` owns the 200 MB cache (keyed by file ID and MD5, since a re-render keeps the ID).
- `ui/written/`: `DraftStore` keeps text typed but not saved, in a file; `Markdown.kt` renders posts, `data/model/PlainText.kt` strips them for posting.
- `ui/<feature>/`: one package per destination. `<Feature>Graph.kt` holds its routes; add detail screens there, not in `ui/Nav.kt`. `ui/components/`: shared pieces. `ui/shell/`: status banner and conflict sheet, shown on every tab.

## Rules
- Screens take `(nav: Nav, repo: PhantomRepository)` and preview with `FakePhantomRepository()`.
- Pass the object the user was looking at to repository writes; its values are what the write is checked against. A new kind of write goes through `EditRules.isAllowed`, `EditBuilder` and a test.
- A Room change needs a version bump and a migration, never a destructive fallback: the queue holds unsent work. Commit the new file in `app/schemas`; `scripts/schema-guard.sh` fails if an old one changed.
- UI follows the m3-expressive skill: theme colours, type and motion only.
- Public repo: no keys, client IDs, sheet ID, emails or real sheet content, tests included.
- Tests run on the JVM; Robolectric for Room.
- Commits, PRs and files carry no attribution lines or model names.
