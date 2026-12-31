# Phone: plan for the app on a third device

Version 1, 31 December 2026. Written for app version 2.0.3.

**What this adds:** the app also runs well on the user's phone, a **Samsung Galaxy S25 Ultra** with S Pen. It is the same app as on the tablet, with everything the tablet can do. Only the layout fits a small screen, and sync works with three devices instead of two.

**What the user does on the phone:** mostly quizzes and flashcards, reading notes, slides and AI notes, and importing recordings. Writing notes is rare, but must work.

## 0. Start here

**START-1** Check that everything is committed and pushed. Work on a branch called `phone` and do not merge it until the user says so. `study` was merged into `main` first, and `phone` starts from `main`. *(Decided 2026-12-31.)*

**START-2** Save this file as `docs/PHONE.md`.

**START-3** Read this plan and the current code. **Write no app code yet.** Then send the user one message with:

1. every difference between this plan and the app
2. your questions, and the points marked **(proposal)**
3. what you found in section 2, because sync is the only real risk here

Use the same form as in `docs/STUDY.md`: number, what the plan says, what the app does, options, your recommendation. Wait for the answers and write them into this file.

**START-4** If you find another difference later, stop that part and ask. Do not decide it yourself. Technical questions are yours.

**START-5** The user wants to be told clearly **when to sign in and when not**. At the end of every message about a new build, add this table for the phone, with one clear answer in each row:

| On the phone | Now? | Why, or what comes first |
| --- | --- | --- |
| Install this version | yes / no | |
| Enter the Microsoft client ID | yes / no | |
| Sign in to OneDrive | yes / no | |
| Enter the Haiku key | yes / no | |
| Pair for quick sync | yes / no | |

- Until you say yes, the answer is no. Say it at once if a yes becomes a no.
- Also say which app is meant, the test app or the real one, and if laptop and tablet must be updated first.
- When everything is ready, give the user the exact order, step by step: update laptop and tablet, "Export everything", install on the phone, enter the ID, sign in, wait for the download, enter the Haiku key.
- No technical lock and no test app on the phone. The user installs nothing there until START-6 is done. **Remind them of this in every message about a new build.** *(Decided 2026-12-31.)*
- The user never sends an ID, key or password in the chat.

**START-6** The user tests with the real app on the phone, in this order: *(Decided 2026-12-31.)*

1. F1 to F3 (section 9.1) are fixed. As many tests with three devices as possible, also with long breaks, lost connections and different versions of the app.
2. The daily backup in OneDrive works, and restoring it was tested (section 2a).
3. The user updates laptop and tablet to the same version.
4. A backup is made, and the user presses "Export everything" on the laptop.
5. Only then the user installs the real app on the phone. It is the version from step 2 of the plan, so that the screens already fit.

If a test shows a risk for the user's notes, tell them and wait.

## 1. Decisions of the user

| Topic | Decision |
| --- | --- |
| Features | Everything the tablet can do, also "Get files for AI" |
| Menu | Same as on the tablet. The sidebar slides in with "Folders". No bar at the bottom |
| Opening a note | Same as on the tablet: the pen is ready, fingers never draw |
| Files on the phone | Everything, also PDFs and recordings |
| OneDrive | Works as on the other devices |
| The six proposals of the planning chat | All accepted: share menu, asking before mobile data, one button for open tabs, pens behind one button if needed, hidden bars for PDFs sideways, Recent scrolled sideways |
| Quick sync | Not on the phone at all (SYNC3-8). *(Changed by the user 2026-12-31.)* |

## 2. Sync with three devices

**This comes first.** The app was planned for two devices. Rule 1 stays: never lose the user's work.

**SYNC3-1** Search the code, the texts and the tests for everything that assumes two devices. Check at least:

- when changes, small files and pictures are removed or combined in OneDrive, and which devices must have them before that ("Tidying up OneDrive")
- the bin: 30 days, "Delete permanently", and a device that was offline for longer
- both sides changed the same text box: there can now be **three** versions
- texts such as "the other device" or "From your laptop"
- "Where your notes are", with the last sync of every device
- study answers, time, queue, resets and the study day from three devices
- device names, IDs and pairing

**SYNC3-2** A phone that is off for weeks must not stop the tablet and the laptop from working or tidying up. When it comes back, it must not bring back deleted things and must not lose its own new work. The fault F1 is fixed first, for laptop and tablet, as version 3.0.0. *(Decided 2026-12-31.)*

**SYNC3-9** Something was deleted, and a device that did not know it yet has new work in it. A window on that device lets the user decide. *(Decided 2026-12-31. It replaces the message of BIN-4 and the silent return of BIN-5 in the SPEC.)*

> **"Taylor series" was deleted while this phone was offline**
> Deleted on your laptop: Mon 4 Jan, 18:20
> Last changed on this phone: Tue 5 Jan, 09:10 (1 page, 34 strokes)
> **Show** · **Keep deleted** · **Restore**

- It says exactly what was deleted, where and when, and what is new on this device since when.
- "Show" opens it only for reading and returns to the window.
- "Keep deleted" leaves it in the bin, with the new work, for 30 days.
- "Restore" brings it back on all devices, with the new work.
- Closing the window without choosing is the same as "Keep deleted". Nothing is ever lost at once.
- Several things at the same time appear as one list, not as several windows.
- It never appears while the pen is down, or in the middle of a question.
- It works the same for notes, pages, lectures, folders and questions.
- Without new work there is no window, and the thing is simply deleted.
- Answers alone are no new work. They stay with the question in the bin, and come back with it. *(Decided 2026-12-31.)*

**SYNC3-10** Files of things that were deleted for good stay in OneDrive until every device knows that they were deleted, at most 30 days. In the app they are gone at once. *(Decided 2026-12-31.)*

**SYNC3-3** Adding the phone to a OneDrive folder that is already full must not change anything for the other two devices.

**SYNC3-4** Automatic tests with three simulated devices, in different orders and with long breaks. All must end with exactly the same content and the same study numbers.

**SYNC3-5** The user has not signed in to OneDrive on the phone yet and waits for your OK. Before the first real sign-in, all three-device tests pass, the user updates laptop and tablet, and makes a backup with "Export everything" on the laptop.

**SYNC3-6** The first download brings everything, which can be several GB. Notes and questions come first, then PDFs and pictures, recordings last. It shows progress, continues after an interruption, and the app can be used meanwhile.

**DATA3-1** Without Wi-Fi, the app asks before it uses mobile data, **for uploads and for downloads**. The window says what and how much: "Upload 1 recording, 84 MB, without Wi-Fi?" with "Now" and "Wait for Wi-Fi".

- With Wi-Fi it never asks.
- Notes, questions, answers and progress are tiny and always sync without asking. Otherwise the window would appear every minute while studying. It only asks for files (PDFs, pictures, recordings), and for anything else above 10 MB together. Files under 2 MB do not ask either, as long as everything that waits is below 10 MB together, because pictures of questions are files too. *(Decided 2026-12-31.)*
- It asks once for everything that is waiting, not once per file. If more files come later, it asks again.
- "Wait for Wi-Fi": the status line says "Waiting for Wi-Fi, 84 MB", and pressing it offers "Now". It starts by itself as soon as there is Wi-Fi.
- If a file that is not on the phone yet is opened, ask for this one file only.
- If the Wi-Fi is lost in the middle, stop and ask before going on with mobile data.
- An Android connection marked as metered, such as a hotspot, counts as mobile data.
- The same on the tablet. The laptop does not ask.
- The phone downloads everything, also things that may never be opened, so that it works offline. Asking for one file is only for the case that it is not there yet. *(Decided 2026-12-31.)*
- App updates wait for Wi-Fi. "Check now" asks. *(Decided 2026-12-31.)*

**SYNC3-7** Large uploads such as recordings continue when the app is in the background or the screen is off, as far as Android allows it. The status line says what is still open. While files move, on the phone and on the tablet, a notification says so, such as "Sending 1 recording, 45 of 84 MB". It disappears afterwards. *(Decided 2026-12-31.)*

**SYNC3-8** No quick sync on the phone: no button, no pairing, no entry in Settings or Help. Build nothing for it. It stays as it is between tablet and laptop. *(Changed by the user 2026-12-31.)*

## 2a. Daily backup in OneDrive

*(New, asked for by the user on 2026-12-31.)*

**BACK-1** Once per study day, for all devices together. The first device that is open after 4:00 and is up to date makes it. It never wakes a device for this.

**BACK-2** Keep the last 2 days, and one that is about a week old. Remove older ones only after the new one is complete and was checked. A fourth one is kept that is on its way to becoming the week-old one, so the oldest is always 7 to 14 days old. *(Decided 2026-12-31.)*

**BACK-3** It has its own folder that sync, tidying up and deleting never touch.

**BACK-4** It contains everything needed to get all notes, questions, answers and progress back. PDFs, pictures and recordings are not copied every day, but a backup must never point to a file that is gone.

**BACK-5** Each device keeps only **one** daily backup, the newest, instead of seven. The app repairs a damaged database with it, also without internet. The ones before every update stay as they are. *(Decided 2026-12-31.)*

**BACK-6** No keys or sign-in data in a backup.

**BACK-7** Settings gets "Restore a backup": a list with date, device and size, then a clear question. The current state is saved first, so that restoring can be undone.

**BACK-8** Restoring has the same result on all devices, and old changes from another device must not undo it. How it works is in section 9.5. The user agreed to it. *(Decided 2026-12-31.)*

**BACK-9** A backup never uses mobile data and never asks. It waits for Wi-Fi, or another device makes it. *(Decided 2026-12-31.)*

---

## 3. Layout

**LAY-1** One app and one APK for tablet and phone. The layout depends on the available width, never on the device name. The narrow layout that already exists is the start.

**LAY-2** Nothing changes on the tablet and the laptop, except where the user agrees.

**LAY-3** Upright and sideways both work. Content keeps clear of the camera, the rounded corners and Android's own bars. Everything that can be pressed stays at least 44 high.

**LAY-4** Nothing is cut off with a larger font size set in Android. Long names get shortened with "...", but the name of the open note or lecture is always visible. On the upright tablet a lecture's name can disappear today: fix this too.

| Screen | On the phone |
| --- | --- |
| **Home** | One column. Study card, Recent, folders. Recent can be scrolled sideways |
| **Top bar** | Back, Folders, name of this place, sync, "...". Only the last part of the path. The status is an icon, and pressing it opens the details |
| **Sidebar** | Slides in over the screen, as in the narrow layout today |
| **Lecture** | The six boxes below each other, same order. Buttons of the prompt bar and Study bar wrap onto a second line |
| **Study page** | Goal, then today, then progress. The wide table becomes one card per subject with time, today, known and learned |
| **Subject** | The same cards per lecture. In the queue, the arrows and "Remove" move into "..." |
| **Quiz** | Full screen. The button "Check answer" and "Next" stays fixed at the bottom, over the whole width. Long questions scroll above it |
| **Match pairs** | Two columns, with smaller spaces. Long texts wrap and are never cut |
| **Flashcards** | The card fills the space. The four buttons stay fixed at the bottom, two by two if they do not fit in one row |
| **"Show slide"** | Full screen instead of a window |
| **PDF and AI notes** | Fit to the width. Turned sideways, the bars get out of the way until the user presses the page |
| **Player** | Full screen, same controls |
| **Dialogs** | Full width. Long ones are full screen, with the buttons fixed at the bottom |
| **Settings, Bin, Help** | One column |

### Notes

**NOTE-1** A page opens fit to the width. Zoom and scroll as on the tablet.

**NOTE-2** Tabs need too much room. Show Back, Home, Folders, the name of the open note, and a button with the number of open tabs. It opens a list where tabs can be changed and closed.

**NOTE-3** The toolbar keeps the same order, and what does not fit moves into "More", as today. If even the tools that always stay do not fit, put the saved pens behind one button that shows the active pen.

**NOTE-4** Panels for shapes, slides and pages come up from the bottom, because there is no room beside the page.

**NOTE-5** The open text box must stay visible above the keyboard. On the tablet the keyboard can cover it today, so fix it for both.

**PEN-1** The S Pen and its button work as on the tablet: draw, hold the button to erase. The app must not need Bluetooth for this, because the pen of this phone has none. The user tries it on the real phone, already in step 2. If the button does not work, tell the user what the phone reports. Do not build a replacement without asking.

**PEN-2** Pen settings belong to the device, as today, so the phone has its own.

## 4. Getting files in and out

**SHARE-1** Recordings, PDFs and question files can be imported with the normal buttons, as on the tablet.

**SHARE-2** The app also appears in Android's share menu, on phone and tablet. The user shares a recording from the recorder app, or a PDF or question file from the Claude app, and then only chooses the lecture. The last used lectures come first, or "New lecture" with a name and a folder. *(Decided 2026-12-31.)*

| Shared file | Goes to |
| --- | --- |
| Audio | Recordings |
| PDF | the app asks: Slides or AI notes |
| Question file | the normal import check |

The original file is never changed. Several files at once are possible. Several question files are imported one after the other, each with the normal check. *(Decided 2026-12-31.)*

**SHARE-3** "Get files for AI" opens the share menu, as on the tablet, so that the files can go to the Claude app. The prompt is on the clipboard.

## 5. Setting it up

**SET-A** The phone gets the same APK and the same updates from GitHub as the tablet. Check if Auto Blocker blocks it there too, and explain it in the same words.

**SET-B** The Microsoft client ID and the Haiku key are entered on the phone too. They are encrypted, stay on the device and are never synced, as on the others.

**SET-C** The first start on a phone explains in a few steps what to do: enter the ID, sign in, wait for the download.

**SET-D** Help, tips and texts must also be right for a phone. "Your tablet" and "your laptop" may no longer be the only devices.

## 6. Steps

After every step: tests pass, `PROGRESS.md` is updated, and the user tries it. Wait before the next step.

| Step | Content | The user can then |
| --- | --- | --- |
| **0. Questions** | Section 0. No code | decide |
| **1. Sync** | F1 as 3.0.0, then section 2, with all tests | use 3.0.0 on laptop and tablet |
| **1a. Backup** | Section 2a, with tests of restoring | restore a backup |
| **2. Study and reading** | Home, folders, lecture, Study, quiz, flashcards, PDFs, player, and the toolbar of notes (NOTE-3). Trying the pen | install the real app on the phone (START-6) and study there |
| **3. Notes and files** | Notes, toolbar, tabs, panels, pen, share menu | do everything the tablet can |
| **4. Finish** | First start, help, texts, speed, both directions | use it every day |

Claude Code tests with the development build and its own data. The user gets the real app, in the order of START-6. *(Decided 2026-12-31.)*

## 7. Finished means

- [ ] Three devices, used offline and synced in every order, show exactly the same.
- [ ] After the phone was off for 40 days, nothing is lost and nothing deleted comes back.
- [ ] Without Wi-Fi, no file is uploaded or downloaded before the user agrees, and studying never causes the window.
- [ ] A quiz started on the phone continues on the tablet and on the laptop.
- [ ] A recording gets from the recorder app into the right lecture, and then to the laptop.
- [ ] A quiz and flashcards can be done with one hand, holding the phone upright.
- [ ] A question zip and an AI note from the Claude app can be imported on the phone.
- [ ] Every screen was looked at upright, sideways and with a large font.
- [ ] Nothing has changed on the tablet and the laptop, except what the user agreed to.

## 8. Not part of this

- An iPhone or web version
- A bar at the bottom, a separate phone app, a reading mode
- Recording inside the app
- Quick sync on the phone
- One button that makes every device sync, or regular checking for that purpose. "Sync all" stays as it is
- Widgets, reminders and notifications to study

---

## 9. Findings and questions, 2026-12-31

Checked before any code was written: the sync code, a throwaway test with three devices, and version 2.0.2 on an emulator with the screen of the phone (384 x 832, upright, sideways and with a font of 150%). Not checked on the real phone. The user answered all questions on the same day.

### 9.1 What was found in sync (section 2)

**Already right.** Combining changes never assumed two devices. The random tests run with 3 devices, some with up to 5, with lost connections, old copies and damaged files, and all end the same. A text box can hold three versions. "Where your notes are" lists every device. The address registered at Microsoft depends only on the app, so the phone needs no change there. Interrupted large files continue where they stopped.

**Not right.** Fixed on 2026-12-31: F1 (version 3.0.0), and on the branch `phone` F2, F3, F4 and F5.

| | What | Proof |
| --- | --- | --- |
| F1 | While one device is away, the others keep all their small files. Once there are 150, **every sync uploads a full copy of all notes**. This already happens with two devices | Test with 400 syncs: 252 full copies instead of 2 |
| F2 | One round does everything in turn. While a large file is on its way, new answers and strokes wait. The phone also only shows up in the list of devices after its first files are done | Test: a small change was sent only after the download had ended |
| F3 | A PDF that was deleted for good disappears from OneDrive after about 10 minutes, without looking if every device knows about it. If the phone restored it while it was off, and does not have the file, the file can be gone everywhere | Test: gone from OneDrive. The tablet still had its copy, which it keeps for a day at least |
| F4 | Every Android device is called "Tablet", and the other version of a text box is always "From your laptop" or "From your tablet" | Code |
| F5 | About 25 texts say "both devices", "your other device", "your tablet" or "your laptop" | Code |
| F6 | Nothing looks at mobile data yet, not even the download of updates | Code |

### 9.2 What was found in the layout (section 3)

**Already right on a phone:** Home, lecture boxes, Study page, progress as cards, quiz, flashcards with the buttons two by two, import, dialogs, sidebar, PDF fit to the width.

**Not right:**

- **Notes, upright:** the tools that always stay need 480, the screen has 384. "More" is outside the screen, and with it text boxes, shapes, slides, pages, saving and syncing.
- **Top bar, upright:** the name of the folder or lecture is gone completely, the sync button is tiny, and "..." is missing.
- **Tabs, upright:** with two notes open, only "D..." and "S..." is left of the names.
- **PDF, sideways:** the bars take more than a quarter of the height.
- Smaller: "Flashcards" is cut to "Fla..." in its box, "This session, tom..." on the first card button, and "Combi..." with a large font.

### 9.3 Questions and answers

All answered by the user on 2026-12-31. The rules above have the details.

| # | Question | Answer | Where |
| --- | --- | --- | --- |
| 1 | Full copies while a device is away (F1) | Fix it now, as 3.0.0 | SYNC3-2 |
| 2 | Keeping the phone away from the real notes | No test app. Tests first, then the real app | START-5, START-6 |
| 3 | New work in something that was deleted | A window lets the user decide | SYNC3-9 |
| 4 | Files that were deleted for good (F3) | They stay until every device knows, at most 30 days | SYNC3-10 |
| 5 | Files without Wi-Fi | Under 2 MB they don't ask, while everything that waits is below 10 MB | DATA3-1 |
| 6 | App updates without Wi-Fi | They wait. "Check now" asks | DATA3-1 |
| 7 | Moving files in the background | With a notification, on phone and tablet | SYNC3-7 |
| 8 | Quick sync on the phone | Not at all | SYNC3-8 |
| 9 | "Goal done" and "Later" | Each device may show it. Nothing changes | |
| 10 | Sharing files into the app | With "New lecture", and several question files one after the other | SHARE-2 |
| 11 | Trying the pen | In step 2 | PEN-1 |

### 9.4 Decided by Claude Code, because it is technical

The user agreed on 2026-12-31.

- Small changes get their own way and never wait for files (F2).
- A device that was away for more than 14 days no longer holds up tidying. It loses nothing, because the full copy in OneDrive has everything.
- Order of the first download: notes and questions, then what is open right now, then PDFs and pictures, recordings last.
- The device is called "Phone" or "Tablet" by the size of its screen. The layout itself only looks at the available room.
- Sideways, the sidebar stays closed on a phone, also when the width alone would be enough.
- Upright, all fixed tools and "More" fit once the pens are behind one button (NOTE-3).
- An Android hotspot usually counts as mobile data. So a tablet on the hotspot of the phone asks before it sends files, as DATA3-1 says.

### 9.5 Second round of questions

The user agreed with all six recommendations on 2026-12-31.

| # | Decision | What did not fit | Decided |
| --- | --- | --- | --- |
| 1 | BACK-5: no daily backups on the devices | The app repairs a damaged database with them. Without one and without internet, it would have to go back to the last update, and only what can still be read from the damaged file is added. Work that was not in OneDrive yet could be lost | Keep **one** on each device, always the newest, instead of seven |
| 2 | BACK-4 and BACK-8: how to restore, and what happens with files | See below | As described below |
| 3 | BACK-9: mobile data by the rules of DATA3-1 | A backup is above 10 MB. The first device after 4:00 is often the phone, so it would ask on many mornings, also before studying | A backup never asks. It waits for Wi-Fi, or another device makes it |
| 4 | BACK-2: 2 days and one that is about a week old | With only three, there is never one that can grow a week old, because the daily ones are removed after 2 days | Keep a fourth one that is on its way to becoming the week-old one. The oldest is then always 7 to 14 days old |
| 5 | SYNC3-9: the window also for questions | If answering counts as new work, deleting questions on one device opens the window on another one that has only answered them | Answers alone don't count as new work. They stay with the question in the bin, and come back with it |
| 6 | START-6: the real app on the phone after step 2 | In step 2, notes still have no reachable "More" when the phone is upright. That was planned for step 3 | Bring the toolbar of notes (NOTE-3) into step 2 |

**How restoring works**

- A backup is a full copy of all changes, like the full copies that sync already makes and checks, with a list of the files it needs.
- Restoring does not replace the database. The app compares the backup with now, and writes the difference as **new changes**: what is missing comes back, what was changed gets its old state, and what is new since then goes to the bin for 30 days. So it reaches the other devices like any other change, and all of them end up the same.
- Changes that another device made before the restoring, and sends later, are older. They cannot delete or change what was restored. New notes and strokes in them are added, because nothing may be lost.
- Answers that were given after the backup stay. A reset, or questions that were deleted since then, are taken back.
- Before that, the current state is saved as a backup of its own, on the device and in OneDrive. "Undo" restores that one in the same way.

**How a backup never points to a missing file**

A file is removed from OneDrive only when both are true: every device knows that it was deleted, or 30 days have passed (SYNC3-10), **and** no backup that is still kept has it on its list. The lists are read again right before anything is deleted. If one cannot be read, nothing is deleted.
