# Phone checklist

What tests on a PC can't show. In order: each part relies on the ones before it. Use a **copy** of the sheet until "Writes" has passed. "Sample" items can use the debug app's sample data; the rest need the signed app, since Google only knows that key.

## 1. First run (signed app)
- [ ] Cold start: Setup appears without a blank or flashing screen. Later, with data, Home fills in below its title by itself (it stayed blank in PC renders until something forced a redraw).
- [ ] Back out of Google's account picker: it says the sign-in was cancelled, not that there's no connection.
- [ ] Leave the Drive box unticked: it asks for both. Then tick both.
- [ ] With two Google accounts on the phone, pick the second one. Syncs must keep using it, also after a restart (Google may not tell the app which account it was). "Use another account" switches.
- [ ] Paste a wrong link, a sheet of another account, then the right one.
- [ ] First sync fills every tab, with the counts the sheet has, and sends no notifications.
- [ ] Leave the app closed for over an hour, then sync: no new sign-in (tokens last one hour).

## 2. Shorts from Drive (signed app)
- [ ] A Short uploaded from the PC plays. **If every one says "Video not found", `drive.file` can't read them: change `GoogleScopes.DRIVE` to `drive.readonly`** and sign in again.
- [ ] Picture in the right shape, sound on, loops without a gap, seek bar drags to the right spot.
- [ ] Music in another app stops when a Short plays; a call or unplugged headphones pauses it.
- [ ] Leaving the screen, locking the phone or switching apps stops the sound; coming back resumes at the same place.
- [ ] Rotation keeps the Short and its position. Offline, one already watched still plays.
- [ ] Double-tap Approve: only the Short on screen gets the answer.

## 3. Writes (copy of the sheet, watch it on the PC)
- [ ] One of each: decide an idea, add a reason, add an idea, pick a clip, approve a Short, change its title and notes, edit a post, change its status, save its link, write a draft. Only those cells change, and new rows land right under the last one.
- [ ] A post starting with `=` stays text.
- [ ] Airplane mode: make five edits, force-stop the app, reconnect: all five arrive once, without opening the app.
- [ ] Turn the network off right after a tap on a slow connection, a few times: no doubled rows.
- [ ] Change a cell on the PC, then the same one on the phone while offline: the clash is shown and nothing is overwritten.
- [ ] Run `phantom ideas archive` between deciding offline and reconnecting: other ideas stay untouched.

## 4. Ideas deck (sample)
- [ ] Swipes feel right in all directions, haptics fire once at the threshold, no dropped frames.
- [ ] On a card longer than the screen, scroll to the end, then make a second long drag up: it mustn't choose Maybe by accident.
- [ ] A back swipe from the edge goes back, and doesn't decide No or Yes. Undo catches a card in mid-air.

## 5. Post editor (sample)
- [ ] The cursor stays above the keyboard in a long post, also after rotation.
- [ ] The back gesture with changes asks first, and its preview animation looks right.
- [ ] Type, then swipe the app away or run `adb shell am kill`: the text is still there, marked unsaved.
- [ ] Settings > Sign out names the unsaved draft as something that will be lost.

## 6. Everything else
- [ ] Shorts > Pick: after choosing a clip the rows close up without a leftover gap.
- [ ] Double-tap a back arrow: never an empty screen.
- [ ] Notifications: permission question in Setup, the switch in Settings (also after denying twice), one notification per kind for new ideas and Shorts, and a tap opens the right screen.
- [ ] Share text and a link from Chrome and YouTube into Phantom, with the app closed and open.
- [ ] TalkBack: decide an idea, review a Short, edit a post. Large font and dark theme on each tab.

## 7. Updates (needs two releases)
- [ ] Install the first release from GitHub in the browser; Play Protect lets it through.
- [ ] After the second release: the sheet slides up, one tap downloads, Android asks to confirm, and may first want "Install unknown apps" for Phantom.
- [ ] The new version opens with the sign-in, waiting edits and drafts intact, and no leftover notification.
- [ ] Cancel the confirmation once: "Install" brings it back.
- [ ] After the third release, Android may install without asking.
