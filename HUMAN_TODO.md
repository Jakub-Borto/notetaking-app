# Things only the user can do

Claude Code keeps this list up to date, adds exact steps when an item becomes relevant, and never waits for it if other work is possible.

## Done

- [x] Register the app with Microsoft: personal accounts only, public client, `http://localhost`. The user has the client ID and will paste it into the app's settings. Never ask for it in chat and never put it in the repository.

## Before the first push

- [ ] Use GitHub's private no-reply email for commits, because the repository is public.
- [ ] Turn on secret scanning and push protection in the repository settings.

## Before the first release

- [ ] Confirm the application ID `app.notetaking.personal`. It can never change after the first real install.
- [ ] Add the GitHub secrets. Claude Code lists the names and where each value is.
- [ ] Back up the signing key from `secrets/` in two safe places.
- [ ] Add the tablet's redirect address to the Microsoft registration. Claude Code gives the exact text.
- [ ] Create the free Android "limited distribution" account, register the app and approve the tablet.

## Tests on real devices

- [ ] Pen test against Samsung Notes on the tablet.
- [ ] First sync between tablet and laptop through OneDrive.
- [ ] Quick sync at home, on a phone hotspot and on campus.
- [ ] Update from one version to the next on both devices.
