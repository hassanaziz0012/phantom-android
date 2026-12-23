# Phantom for Android: spec

Phone companion to the `phantom` CLI (repo `phantom-editor`). It reviews the content calendar Google Sheet.
Kotlin, Compose, Material 3 Expressive, minSdk 33, app ID `me.hassandev.phantom`. Single user.

## Decisions
- **Public repo.** Never commit keys, OAuth secrets, the sheet ID, an email address or real sheet content (tests use made-up rows).
- **Sign-in:** Google `AuthorizationClient` on the phone, no backend. The Cloud project uses the "Personal" audience (no verification, no 7-day expiry). Scopes: `spreadsheets`, plus Drive read access to the Shorts folder (`drive.file` if it can read files uploaded by the desktop client of the same project, else `drive.readonly`; keep it in one constant).
- **Sheet:** the user pastes the sheet link once during setup; stored on the phone.
- **Home** opens on what needs review: counts for ideas, clips to pick, Shorts to approve, drafts, plus what publishes next.
- **Ideas:** swipe deck (right Yes, left No, up Maybe, also buttons, undo) and a filterable list. A swipe never asks for a reason: an optional "Add reason" button sits on the card and in the undo bar.
- **Shorts:** pick clips (Decision): keep and maybe clips, grouped by video in rank order, with dropped ones behind "Show dropped". Then watch rendered ones from Drive and set Status Approved / Rejected. Approving only edits the sheet; uploading stays on the PC.
- **Projects:** view only. phantom overwrites Status, Title, URL and Publish Date. Archived hidden by default. Shows the Next step when the sheet has one. Published videos show the YouTube thumbnail derived from the video URL; others a placeholder.
- **Written:** read, edit the text, change Status, copy or share the post as clean text (no markdown), save the published link (which sets Status to Posted), write new drafts.
- **Also:** quick-add ideas (and Android share target), publishing calendar, offline mode with queued edits, notifications for new items.
- **Updates:** checks GitHub releases on open and in the background, shows what's new, one tap downloads and installs. Also "Check for updates" and a changelog in Settings.
- **CI:** every push to master and every PR runs tests and builds a signed APK artifact (PRs from forks: no secrets). A release happens only on request: `scripts/release.sh` or a `workflow_dispatch` button bumps the version, updates CHANGELOG.md, tags, and publishes the APK.
- **UI:** follow the `m3-expressive` skill (`~/.claude/plugins/marketplaces/m3-expressive/skills/m3-expressive/SKILL.md` and its references). Dynamic colour, light and dark, expressive motion scheme. One or two hero moments in the whole app: the ideas deck is one.

## Sheet tabs (row 1 is headers; find columns by header name, never by position)
| Tab | Columns | The app may write |
|---|---|---|
| YouTube | Project, Title, Status, URL, Publish Date ("December 2, 2026"), Platform, Next step (written by phantom, may be missing) | nothing |
| Ideas | Idea, Source ("comment - url"), Source Type, Confidence Score, Best Formats (comma list), Decision (Yes/No/Maybe), Reason | Decision, Reason; append a row (Source Type "Own idea") |
| Ideas Archive | the Ideas columns + Reviewed | nothing |
| Written | Post (markdown), Platform, Status (Draft/Reviewed/Posted), URL, Media | Post, Status, URL; append a row (Status Draft) |
| Short Videos | Project, Clip ID, Rank, Score, Verdict (keep/maybe/drop/replaced), Duration (s), Decision (Selected/Discarded), Status (Candidate/Rendered/Approved/Rejected/Scheduled/Posted), Title, Hook line, Hook, Alone, Payoff, Pull, Idea, Reason, Transcript, Source times, B-roll, Short path, Long video URL, Posted URLs, Publish date ("2026-12-17 18:28"), Notes, Drive file ID (new, written by phantom) | Decision, Status (only Rendered/Approved/Rejected -> Approved/Rejected), Title, Notes |

YouTube stages: New, Scripted, Added Thumbnail, Recorded, Reviewed, Ready to Schedule, Scheduled, Uploaded, Needs Repackaging, Repurpose, Archived. Unknown values must still display.

## Safe writes
- phantom adds and moves rows at any time (`phantom ideas archive` rewrites the Ideas tab). Never trust a stored row number: before each write, re-read the tab, find the row by key, check the cell still holds the value the user saw, then write only that cell. If it changed or the row is gone, tell the user rather than overwrite.
- Keys: YouTube Project; Short Videos Project + Clip ID; Ideas Idea + Source (duplicates exist: take the first undecided); Written the original Post text + Platform.
- Text is written with `valueInputOption=RAW`, so text starting with `=` never becomes a formula.
- Offline edits go into a persistent queue, in order, and follow the same rules when sent.

## Working here
- Low-RAM machine: run Gradle only as `flock ~/.cache/phantom-android-gradle.lock ./gradlew ...`. Never run an emulator; test on the Pixel 9 over adb.
- Model for conventions, updater, release and CI: `~/Desktop/programming/android/stronger`.
- No Claude links, model names or attribution lines in commits, PRs or files.
