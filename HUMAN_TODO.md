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

- [x] Pen test 1. Result: Engine A (our own) is the choice. Engine B gets thinner when lifting. Found: nothing visible while writing after erasing, and lag with 5,000 strokes. Pressure stays a setting (light or normal). Wish: a circle that shows what is being erased.
- [ ] **Pen test 2 (about 5 minutes).** It already uses the pages of the real app.
  1. Copy `builds/pen-test-2.apk` to the tablet and install it. It replaces the first one.
  2. Write, erase, write again. Is the line there at once, every time?
  3. Hold the pen above the page with the eraser chosen, and hold the S Pen button. Is the circle there and the right size?
  4. Press "Fill page", then write, erase, scroll with one finger and zoom with two. Compare with a full page in Samsung Notes.
  5. Rest your palm on the screen while writing.
  6. Press "Copy results" and paste the text into the chat, with anything that feels wrong.
- [ ] First sync between tablet and laptop through OneDrive.
- [ ] Quick sync at home, on a phone hotspot and on campus.
- [ ] Update from one version to the next on both devices.
