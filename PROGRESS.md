# Progress

A new session continues from here. Read CLAUDE.md first.

## Where things are

- **Build:** `. scripts/env.sh` sets the paths, then `scripts/g.sh <tasks>` runs Gradle with short output. The JDK, Android SDK, Gradle cache and emulator are in `tools/` (not in the repository).
- **Emulator:** `emulator -avd tablet -no-snapshot -no-boot-anim -no-audio` (Tab S10+ resolution, Android 16).
- **Before each commit** `scripts/secret-scan.sh` runs as a git hook. A new clone needs `git config core.hooksPath scripts/hooks`.

## Stages

| Stage | State |
| --- | --- |
| 0 Setup, error pop-up | in progress |
| 1 Pen test | build given to the user, waiting for their result |
| 2 to 10 | not started |

## Waiting for the user

- Pen test on the tablet (HUMAN_TODO.md). If it feels worse than Samsung Notes, that comes before everything else.
