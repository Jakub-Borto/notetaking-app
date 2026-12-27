# Notetaking App

A personal study notes app for one person: pen on an Android tablet, keyboard and mouse on a Windows laptop. Notes, slides, recordings and AI notes in folders and lectures. It works offline and syncs through your own OneDrive, or directly between the two devices in the same Wi-Fi.

What it does is described in [docs/SPEC.md](docs/SPEC.md), how it is built in [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) and [docs/decisions](docs/decisions), and where the work stands in [PROGRESS.md](PROGRESS.md).

## Install

Take the newest version from the Releases page.

- **Windows:** unpack the zip to a folder that OneDrive does not sync, for example `C:\Notes`, and start `Notetaking App.exe`. There is no installer. Everything the app writes is in its folder `data`. To remove the app, delete the folder.
- **Android:** open the APK on the tablet and allow installing it.

Both find new versions by themselves and ask before they install one.

## Back up and restore

- The app makes a backup of the notes every day (the last 7 are kept) and before every update (the last 3). On Windows they are in `data/notes/backups`.
- **OneDrive** has a second copy of everything as soon as it is connected. A new device gets all notes from there: install the app, connect OneDrive, done.
- **Settings, "Export everything"** makes one zip with PDFs, images, recordings and text. Anything can open it. Its format is in [docs/export-format.md](docs/export-format.md).
- **By hand on Windows:** close the app and copy the folder `data`. To restore, put it back. To go back to one backup, close the app, rename `data/notes/notes.db` (delete `notes.db-wal` and `notes.db-shm`), copy a file from `backups` to its place and name it `notes.db`. Connect only one device to OneDrive after that until it has finished syncing.
- A damaged file with notes is noticed at the start. The app then takes the newest good backup, adds everything that can still be read, and keeps the damaged file.

## Build

Needs Git Bash on Windows. `scripts/env.sh` points to a JDK 21 and an Android SDK in `tools/`, which is not in the repository. With your own JDK 21 and `ANDROID_HOME`, `./gradlew` works without it.

```bash
. scripts/env.sh
scripts/g.sh :app:android:assembleRelease -Prelease     # the tablet app
scripts/g.sh :app:desktop:portableZip -Prelease         # the Windows folder as a zip
scripts/g.sh :app:android:assembleFast                  # development build, own ID, never touches real notes
```

Without the signing key in `secrets/` the APK is not signed. After cloning, run `git config core.hooksPath scripts/hooks` once: a scanner then keeps keys and personal data out of every commit.

## Test

```bash
scripts/g.sh checkArchitecture jvmTest :app:desktop:test
scripts/t.sh :ui:screens                   # one module, failures in full
./gradlew jvmTest -Pstress=10              # ten times longer: more than 1,000 kills
```

- Which test covers which requirement: [docs/test-coverage.md](docs/test-coverage.md).
- `scripts/try_*.py` use the real apps like a person, on an emulator and on Windows. `./gradlew :data:onedrive:fakeCloud` is a pretended OneDrive for them.
- Speed: [docs/performance.md](docs/performance.md).

## Release

1. Write what is new under the version in `CHANGELOG.md`, and set the same version in `gradle.properties`.
2. Commit, then `git tag v1.2.3` and `git push origin v1.2.3`.
3. GitHub tests, builds, signs and publishes. The secrets it needs are listed in `HUMAN_TODO.md`.

## Licenses

The font Figtree (SIL Open Font License) and the icons Lucide (ISC) are bundled. All licenses are in `ui/design/src/commonMain/composeResources/files/licenses` and in the app under Settings, "Licenses". After changing libraries, run `python scripts/gen-licenses.py`.
