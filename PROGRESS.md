# Progress

A new session continues from here. Read CLAUDE.md first.

## Where things are

- **Build:** `. scripts/env.sh` sets the paths, then `scripts/g.sh <tasks>` runs Gradle with short output. The JDK, Android SDK, Gradle cache and emulator are in `tools/` (not in the repository).
- **Emulator:** `emulator -avd tablet -no-snapshot -no-boot-anim -no-audio` (Tab S10+ resolution, Android 16).
- **Before each commit** `scripts/secret-scan.sh` runs as a git hook. A new clone needs `git config core.hooksPath scripts/hooks`.

- **Emulator scripts:** `python scripts/try_pentest.py`, `try_pen_button.py` (virtual stylus with pressure and side button), `try_flicker.py` (records at 60 fps and checks every frame). `scripts/droid.py` is the driver behind them. `try_flicker.py` needs `pip install --target tools/py imageio-ffmpeg`.
- **Failed tests in full:** `python scripts/fails.py <module path>`.

## Stages

| Stage | State |
| --- | --- |
| 0 Setup, error pop-up | done |
| 1 Pen test | the user tried tests 1 to 3 on the tablet and likes the pen; test 4 fixes a flicker and waits for their result |
| 2 Notes that cannot get lost | done: domain, merge rules, undo, ink format, simulator, database, backups, damage recovery. Migrations are prepared; there is only one format so far |
| 3 Menus | next |
| 4 Writing | started: canvas with tiles, pens, eraser, zoom, open note with undo and saving |
| 5 to 10 | not started |

## What was tested, and how

- **Merging:** 12,000 random histories on two and three simulated devices per test run, with repetitions, gaps, wrong clocks and purging. All SPEC situations of section 11 as exact tests.
- **Losing nothing:** a second process writes and is killed at random moments, 104 times per test run (`-Pstress=10` for more than 1,000). Full disk, failing writes, damaged and missing database.
- **Pen:** on the emulator with a virtual stylus. On the real tablet by the user (HUMAN_TODO.md).

## Decisions that differ from ARCHITECTURE.md

See `docs/decisions/`: our own low-latency ink instead of Jetpack Ink (chosen by the user), erasing as ranges instead of new strokes, purge rules.

## Waiting for the user

- Pen test 4 (HUMAN_TODO.md). Pen problems come before all other work.
