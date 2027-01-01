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

## MD files for prompts (version 3.2.0, 2027-01-01)

Each of the three prompts can have an MD file (AI-8, decision 14): `PromptFile`, `AiPrompt`, `promptDialog`. `scripts/try_prompt_file.py` tries it with both real apps. `docs/QUESTION_FILES.md` is the guide that the user gives to other chats. The tag `v3.2.0` was pushed on 2027-01-01 with the user's yes.

**New in 3.3.0:** "Sync all" everywhere (`syncNow(m, note)`, `SyncResult.inNote`; the engine always synced everything, only the names and the message were about one place); files dragged from the Explorer into a lecture, after a question that lists them (`DropInto.kt`, DROP-1 to DROP-3, `scripts/try_drop.py` sends the drag events of Windows to the real window, a drag with the real mouse is still to be tried by the user); more than one daily backup on a device is removed at every start (BACK-5).

**New in 3.2.1:** the version "Before writing" of a note has nothing newer in it, also on a slow computer (`AppModel.keepOpening`, SAVE-4). It was found because the test run of 3.1.1 on GitHub failed. Also: a reset begins today's work again at 0, and what was practiced before a lecture was started is part of its list (`StudyBook.findMembers`, TODAY-3, RESET-1). Before, it said "2 of 2 + 96 extra" although 95 items were waiting.

## Files for AI (version 3.1.1, 2027-01-01)

On the laptop "Get files for AI" makes one zip in the Downloads folder (`Platform.toDownloads`) and cleans up its own copies (`Packer.clean`). Endless pages are only split when the user turns it on, also in "Export PDF". PDFs over 100 pages are still split, because Claude looks at pictures only up to 100 pages. Published on 2027-01-01 from `main`, with the user's yes. `scripts/try_ai_files.py` tries it in the real laptop app.

## Phone (branch `phone`, started 2026-12-31)

The plan is `docs/PHONE.md`. The user has answered everything: section 9 has the questions, and each rule has its decision. `study` was merged into `main`, and `phone` starts from `main`. Do not merge `phone` until the user says so.

- **Everything in the plan is built on the branch `phone`** as version 3.1.0 (not merged, not published): sync for three devices (`OneDriveSync.moveFiles`, `removeUnusedFiles`, `DeletionWatch`), mobile data (`hold`, `WifiUi.kt`, `Wifi.kt`), files in the background (`TransferJob`), the backup in OneDrive (`BackupKeeper`, `Restorer`, `BackupUi.kt`, decision 13), the layout for small rooms (`LocalRoom` in `Places.kt`, `PhoneTest`), sharing into the app (`ShareUi.kt`, `ShareTest`), names and texts for more than two devices.
- **Checked:** all tests, 6,000 random restores, and `scripts/try_phone.py`: an emulator with the screen of the phone, the Windows app and a pretended OneDrive. **Not checked:** a real phone, its pen, the real OneDrive with three devices.
- **Next:** the user merges and publishes when they want, then the order in `HUMAN_TODO.md`.
- **The user installs nothing on the phone** before the order in START-6 is done. Every message about a new build has the yes/no table of START-5.

## Stages

| Stage | State |
| --- | --- |
| 0 Setup, error pop-up | done |
| 1 Pen test | done. After four tests on the tablet the user said "works like a charm" |
| 2 Notes that cannot get lost | done |
| 3 Menus | done |
| 4 Writing | done |
| 5 PDFs and slides | done |
| 6 OneDrive | done against a pretended OneDrive. The user connected the real one on 2026-12-27: "works like a charm" |
| 7 Installing and updating | done. 0.9.1 was published by the release workflow on 2026-12-27, and both real devices updated themselves |
| 8 Lecture tools | done |
| 9 Quick sync | done. Tried by the user on one real network on 2026-12-27: "nearly instant". Other networks are open |
| 10 Polish | done, except what only the user can check |

**Next step:** what the user reports from HUMAN_TODO.md. Pen problems come before everything else.

## Study

Quizzes, flashcards and the Study module follow [docs/STUDY.md](docs/STUDY.md). They were built on the branch `study`, which was merged into `main` on 2026-12-31, at the wish of the user. New versions come from `main` now. The branch `study` still exists and is not used any more.

**State on 2026-12-31:** steps 0 to 5 are done, and step 6 up to what only the user can check. All answers are in STUDY.md.

**Step 1, foundation:**

- `domain/study`: learning rules (`Learning`), what counts as right (`Checking`), today, progress and queue (`StudyBook`). `domain/model/StudyChange.kt`: the operations. Decision 10 explains the data.
- `application/study`: reading and checking question files (`QuestionReader`, `SourceMap`), everything that changes something (`Study`). `ZipReader` in `data:files` unpacks them.
- Database format 2 with a migration. `scripts/try_migration.py` opens a filled database of 0.15.3 in the tablet app.

**Step 2, lecture:**

- Three prompts in one window (`promptDialog`), "Get files for AI" with a choice of the prompt (`aiFilesDialog`), the prompt for questions with keys for every file (`QuizPrompt`).
- Study bar, both boxes, import with its windows, imports, all questions, deleting (`StudyUi.kt`), texts with pictures (`StudyTexts.kt`).
- Formulas are drawn by RaTeX (`Formula.kt`, decision 11). The user chose it.
- The test subject is in `testdata/study/test-subject`. `TestSubject.kt` makes it (`WRITE_SUBJECT=1`) and checks every answer and page.
- Tests: `StudyImportTest`, `QuizPromptTest`, `TestSubject`. `scripts/try_questions.py` does it in the tablet app on the emulator.

**Step 3, learning:** `domain/study/Session.kt` (order, repeating, study clock), `SessionModel.kt`, `StudyWindow.kt` (quiz and cards), `SlidesWindow.kt`, `StudyEnd.kt` (reset, goal, end of a session). Tests: `StudySessionTest`.

**Step 4, Study:** `StudyPage.kt` (Study, one subject, tables), `StudyQueue.kt` (queue, subjects, limits). "Next day" is there when `Services.isTest`. Tests: `StudyPageTest`.

**Step 5, Haiku:** `application/study/Grading.kt` (key, tries, waiting answers, costs), module `data/grading` (`HaikuGrader`), `StudyGrades.kt`. Decision 12. Tests: `GradingTest` against `FakeHaiku`, `GradingUiTest`. Never tried with a real key. A pretended Haiku for the apps: `./gradlew :data:grading:fakeHaiku`, then `NOTES_FAKE_HAIKU=http://127.0.0.1:8788` for the laptop, or the file `files/fake-haiku.txt` in the tablet app.

**Step 6, finish:** export (`StudyExport`), help topics, tips, `StudyRulesTest`, STUDY.md in `docs/test-coverage.md`.

**Waiting for the user:** what they think of the first screens (STUDY.md section 12). And whether the tablet shows "Up to date": then no old text notes exist there either (MATH-6), and `aiNoteDialog`, `Organizer.aiNote` and what belongs to it can go. Lists and tables of `Markdown.kt` stay. **Next:** what the user finds with the list in HUMAN_TODO.md.

**Reliability, night of 2026-12-31:** all tests pass (`scripts/g.sh` with every `jvmTest`, `:app:desktop:test`, `checkArchitecture`). `ChaosTest` with `-Pstress=30` (8,400 histories) loses nothing, after three gaps with old copies of the app folder were closed (decision 8, two commits that start with "Sync:"). They are on `main` too since 1.0.0. `scripts/chaos_seed.sh everything:135x200` repeats one history. Both real apps together: `scripts/try_study.py`. Also run on the emulator: `try_migration`, `try_damage`, `try_chaos`, `try_questions`, `try_quiz_keyboard`, `try_big_study`, `try_menus`, `try_writing`, `try_slides`.

**Versions (2026-12-31):** `main` is 1.0.0: the tablet fix for a damaged database, the three sync fixes and a pairing code that could rarely not be read from a photo. The user wanted one download only, so 1.0.0 is not published on its own. `study` is 2.0.0 and has all of it. It is published with the tag `v2.0.0` **from the branch `study`, which is not merged into `main` until the user has tested it**. A fix that is needed before that: on `main` if it concerns the normal app, then into `study`, and publish from `study` as 2.0.1, because the devices never go back to a smaller version.

**2.0.0 is published (2026-12-31)**, and an own copy of 0.15.3 updated itself from the real GitHub page. The user has it: "the notes are fine".

**2.0.1 (2026-12-31), published from `study` too:** after trying 2.0.0 the user wanted that quiz and flashcards are imported on their own, from two files that one prompt makes, that each box has "Delete all" (DEL-3), and that the Study card is always on Home (STUDY.md, decisions 26 and 27, IMP-1, TODAY-4). Also fixed: two calculations of Study at the same time could leave old numbers on the screen (`AppModel.refreshStudy`). The test subject has one zip per box now.

**2.0.2 (2026-12-31), published from `study` too:** the progress tables show the quiz, the flashcards or both (PROG-8), study time is saved for each kind (database format 3: `2.sqm`, `StudyTime.deck`, -1 for older time; the note about catching up is deleted, so what an updated device sent earlier is read again), and "Practice" when today's work is done (SES-6). `python scripts/try_migration.py study` tries the change of the format on the emulator. Example files: format-4 (OldFormatsTest) and format-3 (OldOpFilesTest).

**3.0.0 (prepared on 2026-12-31, on `main`; published only when the user says so):** while a device was away, every sync made a full copy of all notes (SYNC3-2, decision 4). Also checked with 1,500 random histories in which some devices still had the sync of 2.0.3. Two tests that failed only on a very busy computer are sound now: `KillTest` waits for a real save, `UpdateTest` no longer calls a second of silence a dead connection. `ui:screens` tests with three processes, so all tests take about 3.5 minutes instead of 7.5.

**2.0.3 (2026-12-31), published from `study` too; everything except Study is on `main` as well:** an open text box is moved and resized with its frame (TXT-5: `TextFrame`, `TextFrameUi.kt`, `scripts/try_textbox.py`), and lines snap to every 45 degrees while they are drawn when "Snap" is on (OBJ-7, `Snap.drawn`). "Duplicate" for a selection (OBJ-10). Snapping prefers what is on the screen (`Targets.away`): on a long page, things lined up with others far above. Study: a quick second press on plus or minus no longer starts at the number drawn last. Sharpest is the standard for drawing detail (stored as `drawingDetail`), and a page that hardly moves is drawn in full. **Found, and the user does not want it fixed for now (2026-12-31):** slides and PDFs get blurry when zoomed in far (`Pictures`: at most about 4,400 pixels per page), and tall images are read too small, because their width is passed as the longest side (`ObjectPainter`, `Loaded`).

**Example files of the formats of 2.0.0** are stored for OldFormatsTest (format-3, with every type of question) and OldOpFilesTest (format-2). `python scripts/try_release.py <version> <old zip> local` tries an update of the published app before it is published.

## Real notes

**From here on the app can be used for real notes.** Stages 2 and 6 pass all their tests, and a backup is made on the device every day. Since 2026-12-27 the real OneDrive is connected on both devices and holds the second copy.

## Summary: what was tested

**Automatically**, on this computer and at GitHub on Linux and Windows. [docs/test-coverage.md](docs/test-coverage.md) lists the tests of every requirement: 169 of 171 have automated tests, the other two (pen and fingers, hovering pen) were checked by hand.

- **Losing nothing:** more than 1,500 hard kills while writing, importing, syncing and updating (`-Pstress=10`). Everything that was shown as saved was there, and every database was healthy. Also full disk, failing writes, damaged and missing database.
- **Merging:** 120,000 random histories on two and three simulated devices, with repetitions, gaps, wrong clocks, deleting for good and a network that fails at any moment.
- **OneDrive** against a server that cuts connections before, during and after an answer, limits, forgets and runs full. **Quick sync** over a wire that is cut, blocked, changed and recorded.
- **Screens:** the whole app with a real database, used with mouse and keyboard, 75 tests. Pictures land in `build/pictures`.
- **Looks:** the same page on the tablet (emulator), on Windows and in the PDF differs in 0.003% of the pixels.
- **Old formats:** today's database and operation files are stored as test files. Every later version has to read them.

Not possible yet: killing the app during a change of the database format, because there is only one format so far. The copy before such a change and the way back are tested. The tablet scripts need an emulator and run here, not at GitHub.

**By hand, with the real programs** (scripts in `scripts/`):

- Tablet app on the emulator: menus, writing, slides, recording with the screen off and killed in the middle, syncing, update from 0.9.0 to 0.9.1.
- Windows app: syncing with the tablet app (the user's own test case MERGE-10), quick sync with pairing, AI notes, update, a broken update that was rolled back, start and close of the finished folder, nothing left outside of it, and every library with the small Java that is included.

**Not tested, the user has to check** (steps in HUMAN_TODO.md): the pen in the final app over a longer time, quick sync on a hotspot and on campus, a real camera for the pairing code, a whole recorded lecture.

**Real sync problem on 2026-12-27:** after a short loss of the Wi-Fi, the laptop waited up to 15 minutes on a dead connection, because the network library for Windows ignores the limit for silence. `whileMoving` now watches that itself (SYNC-8), and a pressed sync button says what happens (SYNC-9). Tried with both apps: `scripts/try_silence.py`. Released as 0.10.2.

**Released on GitHub:** 0.10.1 on 2026-12-27 with the first list of wishes. A separate copy of the real 0.9.1 updated itself on Windows from the real GitHub page. The tag `v0.10.0` has no release, because the tablet build failed at GitHub within 20 seconds, for a reason that could not be read (the same build worked here and one version later). Such builds now try three times and show the reason. Before that: 0.9.1, the first one. The tag `v0.9.0` has no release, because the signing script was not marked as executable (fixed). `scripts/try_release.py 0.9.1 <zip of 0.9.0>` checked the published files and signature, and a separate copy of the real 0.9.0 updated itself on Windows from the real GitHub page. The user then updated both real devices. Samsung's Auto Blocker had blocked the tablet at first.

**Next version:** the user wants fewer, bigger updates. Changes are collected under "Next" in CHANGELOG.md, which becomes the version number when it is published. **Nothing is pushed to GitHub until the user asks for it.** Done for the next version, from the user's first list (tests, `scripts/try_comfort.py` on the emulator, `scripts/try_comfort_laptop.py` on Windows): shapes that follow the held pen (`HeldShape`), snapping to things out of view and on neighboring pages, text without a box, holding a finger to paste, lower bars, laser pointer (`Tool.Laser`), lists (`Lists`, `ComposeTexts.shown`), lasso as the first tool on the laptop (`scripts/try_laser_lists.py`, `scripts/try_laser_lists_laptop.py`). The user is still collecting wishes.

**Once, outside of the app:** the user wants notes from GoodNotes (PDF files in `goodnotes/`, which is private and ignored) turned into real notes with strokes and images. Plan: a script reads the lines and images of the PDF and writes them with the app's own storage code into a new note. First into a trial folder, then, with the user's yes, a backup and the app closed, into the real data on the laptop, from where it syncs. "Lecture 15" was converted into a trial copy on 2026-12-27 (`goodnotes/tool`: Extract.java reads the PDF, Import.kt writes the note, Compare.kt compares; all of it only on this laptop). All strokes and images arrived. On 2026-12-27 it was added to the real notes on the laptop, with the yes of the user and a backup in `goodnotes/`. More PDFs may follow; the same three tools do it.

**Trying to lose notes on purpose (2026-12-27, published with 0.11.0):** the user asked for it. `ChaosTest` (real database, files and sync engine) puts old copies back, uses copies as twins, empties and damages OneDrive, and lets devices disappear. Before the fixes 61 of 280 runs lost something, only in these unusual situations; ordinary use and lost devices had no failure. After the fixes: 2,240 runs (`-Pstress=8`) without a loss. Decision 8 explains the changes. `scripts/try_chaos.py` does the same with both real apps and a pretended OneDrive. Also fixed: text typed without a pause was not saved, a version from the other device that arrived while typing was replaced, damage found in the background was only reported, and a wrong clock could empty the bin. Not tried: the real OneDrive, the real tablet.

**Version 0.11.0 (2026-12-27), the user's second list:** AI notes are PDFs ("Add PDF" instead of "Paste answer"; text notes from before stay readable). `PdfScreen.kt` is the viewer: PDFs are places with a tab (`Place.Pdf`), next to notes. "Delete permanently" and "Empty bin" (`BinKeeper.deleteForGood`). "Import a PDF as pages" (`importPages`). Page sizes snap (`PageSizes`), drawing does not snap any more. Endless pages have no dashed lines, and a plus button at their end. Found on the way and fixed: undo could show a page again that was deleted for good; dragging the edge of a page could make the app draw without end while the pen was down (completely fixed in 0.12.0); a note that never had a page showed no "Add a page". Tried with both real apps and a pretended OneDrive: `scripts/try_pdfs.py`. It also contains the fixes against losing notes above.

**Version 0.12.0 (2026-12-27):** the user's third list. Whiteboards (`PageState.isBoard`, `Edits.BOARD`, `NoteController.board`, `BoardTest`), folders in any order (`NodeOrder`, `Organizer.placeFolder`, `TreeDrag.drop`) and Back that goes one level up (`Navigation.up`). Decision 9 explains how versions that do not know these things are handled. Tried with both real apps, also with the tablet on this version and the laptop still on 0.11.0, which then was updated: `scripts/try_board.py`. Lectures stay sorted by name; the user was told that this can be changed too.

**Version 0.13.0 (2026-12-27):** the user's fourth list. The app does not record any more (`TabletLeftRecordings` only rescues what an interrupted recording left). `RecordingPlayer.kt` is the player, with sound waves as its timeline (`Waves`, `SoundReader`, decision 6). One hour of M4A takes 6 s on this laptop and about 90 s on the emulator; the real tablet is not measured. Pages of imported PDFs have a fixed size (`PageState.isFixed`), a new custom page begins as A4, the plus button adds half an A4 page, slides open for reading, and the squares for resizing are small at every zoom. Tried with both real apps: `scripts/try_player.py`. The finished Windows folder was checked with `scripts/smoke.sh`.

**Version 0.14.0 (2026-12-27):** the player also shows the real sound waves of 30 seconds (`SoundPart`, REC-7) above the timeline of the whole recording, with 50 values per second instead of 20. Found while trying it and fixed, both also in 0.13.0 on the laptop: a jump before the first Play went back to the beginning, and at its end a recording began again (`FxPlayer.rest`).

**Version 0.15.3 (2026-12-30):** GitHub's test run for the commit of 0.15.2 failed on Windows in one test (PAGE-13): an open note got a changed setting only after it was on the disk. Fixed in `Prefs.update`, with a test. The user also wants the plus button of endless pages exactly on the edge, half on the page and half below it; its size is right. The release of 0.15.2 itself passed its own tests; a copy of 0.15.1 updated itself to it (`scripts/try_release.py`), its backup was there. Not checked on the real tablet.

**Version 0.15.2 (2026-12-29):** the plus button of endless pages hangs below the edge, outside of the paper, and it and the squares for resizing are zoomed with the page (`NoteController.PLUS_HEIGHT`, `afterLast`). The user wants such things to have a size relative to the page, not to the screen. Also fixed: on the tablet the sound waves stayed empty after jumping while a recording plays, because reading a part began again with every second. `SoundWaves.follow` only gives a part up when it is not needed any more, in pieces of 10 seconds (`scripts/try_waves.py`, both apps).

**Version 0.15.1 (2026-12-28, right after 0.15.0):** the plus button of endless pages is small and equally large at every zoom (PAGE-14), and "New note" offers a whiteboard too (PAGE-12). Tried in the real Windows app. A separate copy of 0.14.0 updated itself to 0.15.1 from the real GitHub page (`scripts/try_release.py`): signature, files, backup and the note were right.

**Version 0.15.0 (2026-12-28):**

- The timeline of the whole recording is a plain line, so only the 30 seconds that are shown are read (`Audio.waves(from, to)`, `SoundWaves.need`).
- Scroll bar on the laptop (`ScrollBar`, NAV-15) for notes (`NoteController.scrolled`, `shownPart`, `scrollTo`) and PDFs.
- Progress everywhere (SYNC-12, UI-8). `SyncState.Moving` knows done, total and bytes, and `text()` and `shortText()` are the only place with the words. `Toasts.during` shows work until it is over, `Doing` does it in dialogs, `Later` waits a moment so that nothing flickers. `mayClose` asks before the laptop app closes in the middle of a larger transfer.
- `OneDriveSync.inOrder` fetches the files of the note on the screen first, now also its images and also when it is opened during the transfer.
- Fixed: previews were drawn before their images were read, and kept that way with grey boxes. `Loaded` reads everything first. The same for the preview of an old version and for copying to other apps.
- Tried with both real apps and a local copy of a large collection of notes (about 94,000 strokes, 283 files): `scripts/try_progress.py`. The pretended OneDrive can be slowed down with a file `slow`.

**Prompts:** the user wants one prompt for now. Before flashcards and quizzes are built, look with them at what an API would cost (about 10 dollars a month is fine). If it is too expensive, there will be three kinds of prompts. See docs/IDEAS.md.

## Where the result differs from the documents

- The live ink is our own renderer instead of Jetpack Ink. The user chose it in the pen test (decision 1).
- Snapshots in OneDrive are packed operations instead of a database file (decision 4).
- Quick sync uses a plain encrypted connection instead of a WebSocket, and its own small search instead of a service discovery (decision 7).
- The pairing code is read from a photo, not from a live camera picture (decision 7).
- Going back to the previous version exists only on Windows. Android does not allow it without uninstalling (decision 5).
- Pressure is a slider and the S Pen button stays an eraser until the pen is lifted. The user asked for both, and the SPEC says so now.
- The very first start of a new version on Windows takes 1.5 s instead of 1 s (docs/performance.md).

## Known problems

- None that can lose data and no crash.
- On the emulator, many frames on a page with 5,000 strokes are late. If the tablet shows this too, it is the first thing to work on.
