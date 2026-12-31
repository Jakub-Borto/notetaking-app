# Things only the user can do

Claude Code keeps this list up to date, adds exact steps when an item becomes relevant, and never waits for it if other work is possible.

## Study: what to try and decide (branch `study`)

Claude Code worked on steps 3 to 6 alone during the night of 2026-12-31. This list says what only the user can check. The test app has its own data: never connect it to OneDrive.

**Decide**

- [ ] Do the first real screens look right (STUDY.md, section 12)?
- [ ] Does the tablet show "Up to date"? Then no old text notes exist there, and their code can go (MATH-6).
- [ ] Publish the tablet fix for a damaged database as its own version, or together with Study?
- [ ] The long random tests found three rare gaps in the sync, which the published app has too. All need an old copy of the app folder that is put back or copied, and two of them also a OneDrive that was emptied or damaged. Then the devices could say "Up to date" and still differ. They are fixed on `study` in two commits of their own ("Sync: an old copy ..."). Should they go into the normal app too, together with the tablet fix?
- [ ] On the upright tablet the name of a lecture disappears from the top bar when there is little room. Fix it in the normal app?

**Try**

The test apps are in `builds/`: `notetaking-app-study-test-laptop.zip` (unpack it anywhere outside OneDrive and start "Notetaking App (dev)") and `notetaking-app-study-test-tablet.apk`. They are installed next to your real app, have their own data and a "Next day" button at the end of the Study page. The files to import are in `builds/study-test-files.zip`, for the tablet too.

1. - [ ] **Prepare (5 min).** New folder "Easy math", in it "Lecture 1: Addition". Add the slides, the AI note and "Lecture 1 Addition - Questions.zip" with "Import questions". The same for Lecture 2 and 3.
2. - [ ] **A quiz.** Press "Start" in the box "Quiz". Every type of question comes once. Is it clear each time what to do? Answer one wrong on purpose: it must come back at the end.
3. - [ ] **Dragging on the tablet.** In "Put in order", hold a step and drag it, with a finger and with the pen.
4. - [ ] **Slides.** After an answer, press "Show slide". Scroll, zoom, go back, close it. Is the page the right one, and is the quiz still as it was?
5. - [ ] **Flashcards.** Are the four buttons and the "?" clear?
6. - [ ] **Subject and queue.** Open the folder, "Mark as subject", then "Add to Study" in all three lectures. Open Study from Home. Move a lecture in the queue by dragging and with the arrows.
7. - [ ] **Days.** Finish everything for today, press "Next day", then again. Do Known, Learned and "was" make sense? After two days with 80% known, is Lecture 2 offered at the end of a quiz?
8. - [ ] **Goal.** Set it to 5 minutes and study until the window comes. Does the time stop after a minute without doing anything?
9. - [ ] **More questions.** Import "Lecture 1 Addition - More questions.zip". The old progress must stay.
10. - [ ] **A key for Haiku.** Settings, "Keys and IDs", paste your key from <https://platform.claude.com>, "Test key". Then answer an open question. Is the grade fair, and are the texts short and clear? Claude Code tested this only against a pretended server. Never paste the key into the chat.
11. - [ ] **Without internet.** Flight mode, answer an open question, press "Next". Go online again: does Study say "1 answer was graded"?
12. - [ ] **A real lecture.** "Get files for AI", "Quiz and flashcards", in the chat, then import. Are the questions good?
13. - [ ] **The upright tablet and a small window** on the laptop: does everything fit? Also turn the tablet while the keyboard is open.
14. - [ ] **Later, with the real app on both devices:** start a quiz on the tablet, sync, go on on the laptop. Update both devices before the first import, because 0.15.3 removes files from OneDrive that it does not know.

## Done

- [x] Register the app with Microsoft: personal accounts only, public client, `http://localhost`. The user has the client ID and will paste it into the app's settings. Never ask for it in chat and never put it in the repository.

## Before the first push

- [ ] Use GitHub's private no-reply email for commits, because the repository is public. Commits made by Claude Code in this folder already use it. The very first commit ("Add spec, plan and prototype") still shows your normal email address, and published history is never rewritten here. For your own commits elsewhere: GitHub, Settings, Emails, turn on "Keep my email addresses private" and "Block command line pushes that expose my email".
- [ ] Turn on secret scanning and push protection in the repository settings.

## Connecting OneDrive (done on 2026-12-27, kept for a new device)

- [x] **Laptop:** Settings, "Keys and IDs", paste the client ID, press "Test connection", then "Save". Then press "Connect" and sign in on the page that opens. Nothing else is needed, because `http://localhost` is already registered.
- [x] **Tablet:** first add its address to the registration. In the app: Settings, "Keys and IDs", "Copy" next to "Redirect address of this tablet". Then at <https://entra.microsoft.com>: App registrations, your app, Authentication, "Add a platform", "Mobile and desktop applications", paste the address under "Custom redirect URIs", save. Then do the same three steps as on the laptop.
  - The address belongs to one app and one signing key. The final app has another one than development builds, so do this with the final app. The final app's address is `msauth://app.notetaking.personal/xA4rps%2FW5EGrV35i%2FxwWRecMbfs%3D`
- [x] If "Test connection" says that public client flows must be allowed: Authentication, "Settings" tab (older page: Advanced settings), "Allow public client flows", Yes.
- [ ] Never paste the client ID into the chat or into a file of the repository.

## Before the first release on GitHub

Both apps can already be installed without this (see "Installing"). This part makes updates arrive by themselves.

- [x] (Settled by the first real install on 2026-12-27.) Confirm the application ID `app.notetaking.personal`. It can never change after the first real install.
- [ ] **Back up the folder `secrets/`** (on this computer, not in the repository) in two safe places, for example a USB stick and a password manager: `release.keystore`, `release.password` and `update-key.pem`. Without the keystore the tablet app can never be updated again without uninstalling it. Without `update-key.pem` the apps no longer accept updates.
- [x] Add three secrets to the repository: github.com, your repository, Settings, "Secrets and variables", "Actions", "New repository secret".
  - `ANDROID_KEYSTORE_BASE64`: run `[Convert]::ToBase64String([IO.File]::ReadAllBytes("secrets\release.keystore")) | Set-Clipboard` in PowerShell in this folder, then paste.
  - `ANDROID_KEYSTORE_PASSWORD`: the content of `secrets\release.password`.
  - `UPDATE_KEY`: the whole content of `secrets\update-key.pem`, with its first and last line.
- [x] Then tell Claude Code to publish. It pushes a tag such as `v0.9.1`, and GitHub builds, signs and publishes both apps.
- [ ] Android developer verification. Not needed yet: installing APK files directly is not affected today, and the rules reach Europe in 2027 or later, without an exact date so far (read on 2026-12-27). When the time comes, the "limited distribution" account is free and needs no ID: <https://android.google.com/developerconsole>, choose limited distribution, register the package `app.notetaking.personal` with the SHA-256 fingerprint below, and approve the tablet.
  `00:C0:B0:32:60:51:61:4C:B9:E4:C4:04:24:AC:EE:1F:8E:2C:EA:0A:B8:9F:7F:71:7B:BF:0D:43:A7:A2:02:1E`

## Installing

The finished files of version 0.9.0 are in the folder `builds/` on this computer (not in the repository).

- [x] **Laptop:** unpack `notetaking-app-windows-<version>.zip` to a folder that OneDrive does not sync, for example `C:\Notes`, and start `Notetaking App.exe`. Windows may show "Windows protected your PC", because the app is not signed by a paid certificate: "More info", "Run anyway". Everything the app writes stays in its folder `data`.
- [x] **Tablet:** copy `notetaking-app-android-<version>.apk` to the tablet, open it in "My Files" and allow installing from there. For the first update inside the app, Android asks once more for the app itself.

## Tests on real devices

- [x] Pen test 1. Result: Engine A (our own) is the choice. Engine B gets thinner when lifting. Found: nothing visible while writing after erasing, and lag with 5,000 strokes. Pressure stays a setting (light or normal). Wish: a circle that shows what is being erased.
- [x] Pen test 2. Result: "feels really good", also fast on a full page. Wishes: pressure even lighter and as a slider; the S Pen button stays an eraser until it was let go and the pen was lifted.
- [x] Pen test 3. Found: a stroke sometimes disappears for a split second when the pen lifts.
- [x] Pen test 4. Result: "works like a charm". The pen is decided.
- [x] (The user said on 2026-12-27 that everything on the list was tested, without reporting a problem.) **Pen in the final app:** write on the tablet for a few minutes and fill one page completely. Is it as good as in the last pen test?
- [x] (The user said on 2026-12-27 that everything on the list was tested, without reporting a problem.) After the next update: draw a line, hold still and keep moving. Hold a finger on the page and paste. Does "Paste" ever appear by itself while your hand rests on the page?
- [x] First sync between tablet and laptop through OneDrive. Result (2026-12-27): "works like a charm".
- [x] Pair the devices: laptop, Settings, "Paired devices", "Pair new". Tablet, the same place, "Take a photo of the code". Then open the same note on both and write.
- [x] Quick sync on a first real network. Result (2026-12-27): "nearly instant".
- [x] (The user said on 2026-12-27 that everything on the list was tested, without reporting a problem.) Quick sync on the other networks: at home, on a phone hotspot and on campus.
- [x] (The user tested this on 2026-12-27.) After the update to 0.11.0: add a PDF under "AI notes" and zoom in it with two fingers, import a PDF as pages, and drag the edge of a custom page until it snaps.
- [x] (The user tested this on 2026-12-27.) After the update to 0.12.0 on both devices: write on a whiteboard with the pen, throw it in every direction with a finger, zoom far out, and drag a folder between two others (hold it first on the tablet).
- [ ] After the update to 0.15.3, on the tablet: play a long recording and jump around on the timeline. Do the sound waves always come, and how long do they take? Zoom on an endless page and look at the plus button at its lower edge.
- [ ] After the update to 0.15.1: watch the first sync of the notes from GoodNotes on both devices, scroll quickly through a full one on the tablet, and use the scroll bar on the laptop. Does anything lag, and is there still a moment where you don't know what the app is doing?
- [ ] After the update to 0.14.0: open a long recording on both devices, and drag the 30 seconds of sound waves. How long do the sound waves take to appear, and does jumping feel right?
- [x] Update from one version to the next on both devices. Result (2026-12-27, 0.9.0 to 0.9.1): both worked. Samsung's Auto Blocker has to be off while the tablet installs an update.
