# Plan

Go through the stages in order and do not stop in between. Every stage ends with passing tests, an updated `PROGRESS.md`, a push, and a build the user can try.

When a check needs the real tablet, laptop, campus Wi-Fi or an account, add it to `HUMAN_TODO.md` and continue. When the user reports a result, handle it before other work. **Reports about lost notes come first, then the pen, then everything else.**

## Stage 0: Setup

- Download JDK 21 and the Android command-line tools into `tools/`. Leave the user's own Java alone.
- Create the modules, version catalog, architecture check, secret scanner, `.gitignore`, and the GitHub Actions workflows.
- Create `HUMAN_TODO.md`, `PROGRESS.md` and `docs/decisions/`.
- Build an empty app for both devices.
- Build the error pop-up now (ERR-1 to ERR-8), so that every later problem is visible.

## Stage 1: Pen test

- A separate small build: one page with the grid, three pens, eraser, undo, S Pen button, pressure, and a button that fills the page with 5,000 strokes.
- On-screen numbers: frame times, missed frames, and time from input to drawing where it can be measured.
- Give the user this build as early as possible, with a short test: compare it with Samsung Notes for small handwriting, fast scribbles and long lines.
- Continue with stage 2 while waiting. If the user says it feels worse than Samsung Notes, fixing that comes before all other work.
- Also try the other risky parts now, with small experiments: ink that looks the same on Windows, PDF export with vector ink, uploads to the OneDrive app folder, and whether Windows stays clean outside the app folder.

## Stage 2: Notes that cannot get lost

- Domain model, operation log, current state, undo groups, merge rules, ink format, file storage, backups, migrations.
- The two-device simulator in `testkit`.
- No sync yet, but all changes are already recorded as operations.

## Stage 3: Menus

- Home, hierarchy, folders with colors, lectures, prompts, bin, settings, help, dialogs, Back and Home, hover labels. Match the prototype.

## Stage 4: Writing

- Note screen with tabs, toolbar and slide-in hierarchy.
- All four page types, resizing in all directions, cutting and undo.
- Tiles, previews, three pages in RAM, level of detail.
- Pens, pressure, eraser, S Pen button, touch and palm handling, mouse drawing.
- Text boxes, images, lasso, clipboard, shapes, My shapes, quick shapes, snapping.
- Version history.

## Stage 5: PDFs and slides

- Import, slide panel, slide pages, writing on a whole PDF, export, sharing.

## Stage 6: OneDrive

- Sign-in, Keys and IDs, upload, download, merging, snapshots, status line, sync buttons, conflict dialog, bin on both devices.
- Test against a fake Graph server that can be slow, fail, limit requests and cut connections. Test with the real one once the user has connected it.

## Stage 7: Installing and updating

- Portable Windows folder, signed APK, releases page, update check, install, going back to the previous version.
- **From here on the user can use the app for real notes.** Say so clearly in `PROGRESS.md`, but only once stages 2 and 6 pass all their tests.

## Stage 8: Lecture tools

- Recording, import and playback, files for AI, AI notes.

## Stage 9: Quick sync

- Pairing, discovery, direct connection, switch, fallback to OneDrive.
- The user tests it at home, on a hotspot and on campus. Being blocked on campus is an expected result, not a bug.

## Stage 10: Polish

- Every requirement in the SPEC checked one by one. Usability check of every screen. All speed targets measured. Help page, first-time tips, licenses, export everything.

---

## Tests that must exist

**Every requirement ID** in the SPEC has at least one automated test, or an entry in `HUMAN_TODO.md` that explains why a person must check it. Keep the list in `docs/test-coverage.md`.

**Losing nothing**

1. Kill the app at random moments during writing, erasing, typing, resizing, importing, syncing, updating and migrating, at least 1,000 times. After each restart, everything that was shown as saved is there and the database is healthy.
2. Full disk, failing writes, a damaged database, a missing file: no loss of what was saved, and a clear message.
3. Every older database and ink version opens in the newest app.

**Merging**

4. Random operations on two and three simulated devices, exchanged in random order, repeated, delayed and with gaps: all devices end up identical. At least 10,000 runs.
5. MERGE-10, the user's own case, exactly as written, including both devices changing the same page.
6. Erased on one device, moved on the other: it stays erased.
7. Same text box edited on both: both versions kept. Deleted on one, edited on the other: it stays.
8. Page made smaller on one, written on outside the edge on the other: the writing stays and the page grows.
9. Note deleted on one, edited on the other: in the bin on both, with the new work, restorable.
10. Wrong clocks: one device a day ahead, one a year behind. Nothing is lost.
11. The same changes arriving through quick sync and OneDrive appear once.

**Pages and ink**

12. Resizing from every edge and corner, smaller and larger. Ink cut exactly at the edge, images kept while partly visible, everything back after one undo.
13. A slide can never be cut off, from any edge or corner, including on touch and with keys.
14. Erasing the middle of a stroke leaves two pieces with unchanged thickness.
15. The same page drawn on Android, on Windows and in an exported PDF looks the same, compared as images with a small tolerance.
16. Undo and redo for every kind of action, mixed and repeated 200 times, always returns to exactly the same state.
17. No objects are created while a stroke is being drawn.

**Sync**

18. Connection lost at every step of an upload or download, expired sign-in, rate limits, slow and reordered answers.
19. Snapshots: a device that was away for months still catches up. No operation is deleted before every device has it.
20. Quick sync with lost connections, restarts and a device that does not have the note yet.

**Interface**

21. Walk through every path in the prototype on both apps, with automated UI tests.
22. Back returns through every place in the right order.
23. Every button has a label, can be reached by keyboard on the laptop, and does something.
24. Portrait, landscape and small windows: nothing is cut off.
25. The error pop-up: errors on the main thread, on background threads and at start, repeated errors, errors while drawing, and a check that no note content or key is in the report.

**Speed**

26. All targets in SPEC section 15, measured on release builds, with results in `docs/performance.md`. Numbers from an emulator are only a hint; say so.

Run an Android emulator if this computer supports it. If not, use the emulator in GitHub Actions.

## Finished means

- Every requirement in the SPEC is built, or listed in `PROGRESS.md` as blocked with the exact reason.
- All tests above exist and pass, locally and in GitHub Actions.
- Both apps were started and used, and every path in the prototype works for real.
- No known bug can lose data, and no known crash is open.
- `HUMAN_TODO.md` contains only things that truly need the user, each with exact steps.
- `README.md` explains how to build, test, release, back up and restore.
- A final summary in `PROGRESS.md` lists what was tested automatically, what was tested by hand, what the user still has to check, and every place where the result differs from the SPEC.

Do not call it finished before all of this is true.
