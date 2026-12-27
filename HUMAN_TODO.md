# Things only the user can do

Claude Code keeps this list up to date, adds exact steps when an item becomes relevant, and never waits for it if other work is possible.

## Done

- [x] Register the app with Microsoft: personal accounts only, public client, `http://localhost`. The user has the client ID and will paste it into the app's settings. Never ask for it in chat and never put it in the repository.

## Before the first push

- [ ] Use GitHub's private no-reply email for commits, because the repository is public. Commits made by Claude Code in this folder already use it. The very first commit ("Add spec, plan and prototype") still shows your normal email address, and published history is never rewritten here. For your own commits elsewhere: GitHub, Settings, Emails, turn on "Keep my email addresses private" and "Block command line pushes that expose my email".
- [ ] Turn on secret scanning and push protection in the repository settings.

## Connecting OneDrive (now possible)

- [ ] **Laptop:** Settings, "Keys and IDs", paste the client ID, press "Test connection", then "Save". Then press "Connect" and sign in on the page that opens. Nothing else is needed, because `http://localhost` is already registered.
- [ ] **Tablet:** first add its address to the registration. In the app: Settings, "Keys and IDs", "Copy" next to "Redirect address of this tablet". Then at <https://entra.microsoft.com>: App registrations, your app, Authentication, "Add a platform", "Mobile and desktop applications", paste the address under "Custom redirect URIs", save. Then do the same three steps as on the laptop.
  - The address belongs to one app and one signing key. The final app has another one than development builds, so do this with the final app. (Stage 7 writes the exact address here.)
- [ ] If "Test connection" says that public client flows must be allowed: Authentication, Advanced settings, "Allow public client flows", Yes.
- [ ] Never paste the client ID into the chat or into a file of the repository.

## Before the first release

- [ ] Confirm the application ID `app.notetaking.personal`. It can never change after the first real install.
- [ ] Add the GitHub secrets. Claude Code lists the names and where each value is.
- [ ] Back up the signing key from `secrets/` in two safe places.
- [ ] Create the free Android "limited distribution" account, register the app and approve the tablet.

## Tests on real devices

- [x] Pen test 1. Result: Engine A (our own) is the choice. Engine B gets thinner when lifting. Found: nothing visible while writing after erasing, and lag with 5,000 strokes. Pressure stays a setting (light or normal). Wish: a circle that shows what is being erased.
- [x] Pen test 2. Result: "feels really good", also fast on a full page. Wishes: pressure even lighter and as a slider; the S Pen button stays an eraser until it was let go and the pen was lifted.
- [x] Pen test 3. Found: a stroke sometimes disappears for a split second when the pen lifts.
- [x] Pen test 4. Result: "works like a charm". The pen is decided.
- [ ] First sync between tablet and laptop through OneDrive.
- [ ] Quick sync at home, on a phone hotspot and on campus.
- [ ] Update from one version to the next on both devices.
