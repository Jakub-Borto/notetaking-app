# Things only the user can do

Claude Code keeps this list up to date, adds exact steps when an item becomes relevant, and never waits for it if other work is possible.

## Done

- [x] Register the app with Microsoft: personal accounts only, public client, `http://localhost`. The user has the client ID and will paste it into the app's settings. Never ask for it in chat and never put it in the repository.

## Before the first push

- [ ] Use GitHub's private no-reply email for commits, because the repository is public. Commits made by Claude Code in this folder already use it. The very first commit ("Add spec, plan and prototype") still shows your normal email address, and published history is never rewritten here. For your own commits elsewhere: GitHub, Settings, Emails, turn on "Keep my email addresses private" and "Block command line pushes that expose my email".
- [ ] Turn on secret scanning and push protection in the repository settings.

## Before the first release

- [ ] Confirm the application ID `app.notetaking.personal`. It can never change after the first real install.
- [ ] Add the GitHub secrets. Claude Code lists the names and where each value is.
- [ ] Back up the signing key from `secrets/` in two safe places.
- [ ] Add the tablet's redirect address to the Microsoft registration. Claude Code gives the exact text.
- [ ] Create the free Android "limited distribution" account, register the app and approve the tablet.

## Tests on real devices

- [ ] **Pen test against Samsung Notes on the tablet (please do this first, about 5 minutes).**
  1. Copy `builds/pen-test-1.apk` from this folder to the tablet (USB cable, OneDrive or Quick Share).
  2. On the tablet, open the file in "My Files" and press Install. If Android asks, allow My Files to install apps. If Samsung's "Auto Blocker" stops it: Settings, Security and privacy, Auto Blocker, off. Turn it on again afterwards.
  3. In Settings, Display, Motion smoothness must be "Adaptive" (120 Hz).
  4. Write the same three things in Samsung Notes, in "Engine A" and in "Engine B": a few lines of small handwriting, fast scribbles, long lines.
  5. Hold the S Pen button and erase. Try the pressure settings. Rest your palm on the screen while writing.
  6. Press "Fill page" (5,000 strokes) and write again on top.
  7. After each engine press "Copy results" and paste the text into the chat. Add which one feels best, and whether anything jumps, lags or changes when you lift the pen.
- [ ] First sync between tablet and laptop through OneDrive.
- [ ] Quick sync at home, on a phone hotspot and on campus.
- [ ] Update from one version to the next on both devices.
