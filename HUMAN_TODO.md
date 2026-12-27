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
- [x] Pen test 2. Result: "feels really good", also fast on a full page. Wishes: pressure even lighter and as a slider; the S Pen button stays an eraser until it was let go and the pen was lifted.
- [x] Pen test 3. Found: a stroke sometimes disappears for a split second when the pen lifts.
- [ ] **Pen test 4 (2 minutes).** Install `builds/pen-test-4.apk` over the last one.
  1. Write many short strokes. Does one still disappear for a moment when you lift the pen?
  2. Find the pressure you like with the slider and tell Claude Code the number.
  3. Hold the S Pen button, erase, let go while still touching: it must keep erasing until you lift.
  4. Press "Copy results" and paste the text.
- [ ] First sync between tablet and laptop through OneDrive.
- [ ] Quick sync at home, on a phone hotspot and on campus.
- [ ] Update from one version to the next on both devices.
