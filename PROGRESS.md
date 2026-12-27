# Progress

A new session continues from here. Read CLAUDE.md first.

## Where things are

- **Build:** `. scripts/env.sh` sets the paths, then `scripts/g.sh <tasks>` runs Gradle with short output. The JDK, Android SDK, Gradle cache and emulator are in `tools/` (not in the repository).
- **Emulator:** `emulator -avd tablet -no-snapshot -no-boot-anim -no-audio` (Tab S10+ resolution, Android 16).
- **Before each commit** `scripts/secret-scan.sh` runs as a git hook. A new clone needs `git config core.hooksPath scripts/hooks`.

- **Emulator scripts:** `python scripts/try_pentest.py`, `try_pen_button.py` (virtual stylus with pressure and side button), `try_flicker.py` (records at 60 fps and checks every frame). `scripts/droid.py` is the driver behind them. `try_flicker.py` needs `pip install --target tools/py imageio-ffmpeg`.
- **Tests of one module with failures in full:** `scripts/t.sh :ui:screens [filter]`.
- **Both apps with a pretended OneDrive:** `./gradlew :data:onedrive:fakeCloud`, `./gradlew :app:desktop:drive -Pfake=http://127.0.0.1:8787`, then `python scripts/try_sync.py`. `scripts/laptop.py` uses the Windows window like a person, without touching the real mouse.
- **Trying the tablet app:** build with `scripts/g.sh :app:android:assembleFast`, then `python scripts/try_menus.py` or `try_writing.py`.

## Stages

| Stage | State |
| --- | --- |
| 0 Setup, error pop-up | done |
| 1 Pen test | done. After four tests on the tablet the user said "works like a charm" |
| 2 Notes that cannot get lost | done: domain, merge rules, undo, ink format, simulator, database, backups, damage recovery. Migrations are prepared; there is only one format so far |
| 3 Menus | done: all screens and dialogs of the prototype on both devices |
| 4 Writing | done: pages, resizing, pens, eraser, lasso, shapes, quick shapes, snapping, text, images, clipboard, history, detail levels. Speed is measured in stage 10 |
| 5 PDFs and slides | done: import, slide panel, writing on slides and whole PDFs, export with vector ink and selectable text |
| 6 OneDrive | done against a pretended OneDrive. **The real one was never used yet**: the user has to connect it (HUMAN_TODO.md) |
| 7 Installing and updating | done: portable Windows folder, signed APK, signed updates, return to the previous version. The release workflow has never run, because it needs three secrets from the user (HUMAN_TODO.md) |
| 8 Lecture tools | done: recording that survives a crash, import, playing, files for AI, AI notes with tables, code and formulas |
| 9 Quick sync | done and tried between the real Windows app and the emulator. Finding each other in a real Wi-Fi could not be tried here |
| 10 Polish | in progress |

## Real notes

**From here on the app can be used for real notes**, on one device. Stages 2 and 6 pass all their tests, and every day a backup is made on the device. Until OneDrive was connected and tried for real (HUMAN_TODO.md), keep paper or another copy of anything important, because the second copy does not exist yet.

## What was tested, and how

- **Merging:** 12,000 random histories on two and three simulated devices per test run, with repetitions, gaps, wrong clocks and purging. All SPEC situations of section 11 as exact tests.
- **Losing nothing:** a second process writes and is killed at random moments, 104 times per test run (`-Pstress=10` for more than 1,000). Full disk, failing writes, damaged and missing database.
- **Screens:** `ui/screens` runs the real app without a window (real database) and uses it with mouse and keyboard: `scripts/t.sh :ui:screens`. Pictures land in `build/pictures`.
- **PDF:** rotated pages, crop boxes, mixed sizes, protected and damaged files, 200 pages. The exported page and the screen differ in 0.005% of the pixels (Windows).
- **OneDrive:** the real HTTP client against a pretended server that cuts connections, limits and forgets (`:data:onedrive`). 400 random histories with failures and restarts per run. The user's own test case (MERGE-10) by hand with the real Windows app and the emulator. Not tested: Microsoft's real servers and the real sign-in.
- **Updating:** by hand with real files on Windows (0.7.0 to 0.7.1, and a broken version that was rolled back, `scripts/try_update.py`) and on the emulator (0.9.0 to 0.9.1, `scripts/try_update_tablet.py`). Notes stayed, a backup was made. `scripts/try_portable.ps1` shows that the Windows app leaves nothing outside its folder.
- **Recording:** on the emulator with the screen off and killed in the middle: everything up to that moment was there at the next start (`scripts/try_recording.py`). Windows plays the same file. Not tested: a whole lecture on the real tablet.
- **Quick sync:** two real databases over a wire that is cut, blocked, changed and recorded (`:data:quicksync`). One stroke: under 0.1 s, 200 strokes: 0.6 s, both on this computer. By hand with `scripts/try_quick.py`. Not tested: a real Wi-Fi, a hotspot, campus, and reading the code with a real camera.
- **Pen:** on the emulator with a virtual stylus. On the real tablet by the user (HUMAN_TODO.md).

## Decisions that differ from ARCHITECTURE.md

See `docs/decisions/`: our own low-latency ink instead of Jetpack Ink (chosen by the user), erasing as ranges instead of new strokes, purge rules.

## Waiting for the user

- Nothing at the moment. Pen problems come before all other work.
