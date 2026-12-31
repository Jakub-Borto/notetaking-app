# Phone: plan for the app on a third device

Version 1, 31 December 2026. Written for app version 2.0.3.

**What this adds:** the app also runs well on the user's phone, a **Samsung Galaxy S25 Ultra** with S Pen. It is the same app as on the tablet, with everything the tablet can do. Only the layout fits a small screen, and sync works with three devices instead of two.

**What the user does on the phone:** mostly quizzes and flashcards, reading notes, slides and AI notes, and importing recordings. Writing notes is rare, but must work.

## 0. Start here

**START-1** Check that everything is committed and pushed. Work on a branch called `phone` and do not merge it until the user says so.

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
- Technical protection as well: until the three-device tests pass, phone builds must not be able to connect to the real OneDrive folder. The sign-in says "Not ready yet" there.
- The user never sends an ID, key or password in the chat.

## 1. Decisions of the user

| Topic | Decision |
| --- | --- |
| Features | Everything the tablet can do, also "Get files for AI" |
| Menu | Same as on the tablet. The sidebar slides in with "Folders". No bar at the bottom |
| Opening a note | Same as on the tablet: the pen is ready, fingers never draw |
| Files on the phone | Everything, also PDFs and recordings |
| OneDrive | Works as on the other devices |
| The six proposals of the planning chat | All accepted: share menu, asking before mobile data, one button for open tabs, pens behind one button if needed, hidden bars for PDFs sideways, Recent scrolled sideways |
| Quick sync | Available as on the tablet, but probably rarely used. Do not spend much time on it |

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

**SYNC3-2** A phone that is off for weeks must not stop the tablet and the laptop from working or tidying up. When it comes back, it must not bring back deleted things and must not lose its own new work.

**SYNC3-3** Adding the phone to a OneDrive folder that is already full must not change anything for the other two devices.

**SYNC3-4** Automatic tests with three simulated devices, in different orders and with long breaks. All must end with exactly the same content and the same study numbers.

**SYNC3-5** The user has not signed in to OneDrive on the phone yet and waits for your OK. Before the first real sign-in, all three-device tests pass, the user updates laptop and tablet, and makes a backup with "Export everything" on the laptop.

**SYNC3-6** The first download brings everything, which can be several GB. Notes and questions come first, then PDFs and pictures, recordings last. It shows progress, continues after an interruption, and the app can be used meanwhile.

**DATA3-1** Without Wi-Fi, the app asks before it uses mobile data, **for uploads and for downloads**. The window says what and how much: "Upload 1 recording, 84 MB, without Wi-Fi?" with "Now" and "Wait for Wi-Fi".

- With Wi-Fi it never asks.
- Notes, questions, answers and progress are tiny and always sync without asking. Otherwise the window would appear every minute while studying. It only asks for files (PDFs, pictures, recordings), and for anything else above 10 MB together. **(proposal for this limit)**
- It asks once for everything that is waiting, not once per file. If more files come later, it asks again.
- "Wait for Wi-Fi": the status line says "Waiting for Wi-Fi, 84 MB", and pressing it offers "Now". It starts by itself as soon as there is Wi-Fi.
- If a file that is not on the phone yet is opened, ask for this one file only.
- If the Wi-Fi is lost in the middle, stop and ask before going on with mobile data.
- An Android connection marked as metered, such as a hotspot, counts as mobile data.
- The same on the tablet. The laptop does not ask.

**SYNC3-7** Large uploads such as recordings continue when the app is in the background or the screen is off, as far as Android allows it. The status line says what is still open.

**SYNC3-8** Quick sync stays between two devices at a time. The phone can be paired like the tablet. Do not build a connection of three.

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

**PEN-1** The S Pen and its button work as on the tablet: draw, hold the button to erase. The app must not need Bluetooth for this, because the pen of this phone has none. The user tries it on the real phone. If the button does not work, tell the user what the phone reports. Do not build a replacement without asking.

**PEN-2** Pen settings belong to the device, as today, so the phone has its own.

## 4. Getting files in and out

**SHARE-1** Recordings, PDFs and question files can be imported with the normal buttons, as on the tablet.

**SHARE-2** The app also appears in Android's share menu, on phone and tablet. The user shares a recording from the recorder app, or a PDF or question file from the Claude app, and then only chooses the lecture. The last used lectures come first.

| Shared file | Goes to |
| --- | --- |
| Audio | Recordings |
| PDF | the app asks: Slides or AI notes |
| Question file | the normal import check |

The original file is never changed. Several files at once are possible.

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
| **1. Sync** | Section 2, with all tests | nothing to see yet |
| **2. Study and reading** | Home, folders, lecture, Study, quiz, flashcards, PDFs, player | study on the phone |
| **3. Notes and files** | Notes, toolbar, tabs, panels, pen, share menu | do everything the tablet can |
| **4. Finish** | First start, help, texts, speed, both directions, real sign-in | use it every day |

Until the user's real sign-in, test with the test app and its own data. Update tablet and laptop before the phone joins the real OneDrive.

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
- Quick sync between three devices at once
- Widgets, reminders and notifications to study

---

## 9. Findings and questions, 2026-12-31

Checked before any code was written: the sync code, a throwaway test with three devices, and version 2.0.2 on an emulator with the screen of the phone (384 x 832, upright, sideways and with a font of 150%). Not checked on the real phone. **The questions are open until the user has answered them.**

### 9.1 What was found in sync (section 2)

**Already right.** Combining changes never assumed two devices. The random tests run with 3 devices, some with up to 5, with lost connections, old copies and damaged files, and all end the same. A text box can hold three versions. "Where your notes are" lists every device. The address registered at Microsoft depends only on the app, so the phone needs no change there. Interrupted large files continue where they stopped.

**Not right.**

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

### 9.3 Questions

| # | Plan | App today | Options | Recommendation |
| --- | --- | --- | --- | --- |
| 1 | SYNC3-2: a phone that is off must not disturb the others | F1 already happens with two devices | a) fix it now for everyone, as 2.0.4. b) together with the phone | **a.** Nothing gets lost, but it wastes time and data |
| 2 | START-5: phone builds cannot reach the real OneDrive | One APK for all devices, so there is no "phone build". Version 2.0.3 could be installed on the phone and sign in today | a) the phone only gets the test app with its own name and its own data, and its sign-in says "Not ready yet". The real app comes at the very end. b) block phones in the real app too | **a.** Notes and answers made in the test app are thrown away at the end. Until then, please don't install the real app on the phone |
| 3 | "Nothing deleted comes back" | If a device has new work in something that was deleted meanwhile, it comes back **into the bin** for 30 days (BIN-5) | a) keep. b) delete the new work too | **a**, because of rule 1. Without new work nothing comes back |
| 4 | SYNC3-2: lose nothing | F3 | a) files that were deleted for good stay in OneDrive until every device knows about it, at most 90 days. b) as today | **a.** "Delete permanently" then frees the space in OneDrive later, not at once |
| 5 | DATA3-1: ask for files, and for anything above 10 MB **(proposal)**. Studying never causes the window | Pictures of questions are files too, so they would cause it | a) files under 2 MB don't ask, as long as everything that waits is below 10 MB together. b) ask for every file | **a** |
| 6 | DATA3-1 says nothing about app updates | They are downloaded by themselves, about 25 MB, also with mobile data | a) wait for Wi-Fi. "Check now" asks. b) as today | **a** |
| 7 | SYNC3-7: uploads continue in the background. Section 8: no notifications to study | Android only allows this with a visible notification while files are moving | a) show "Sending 1 recording, 45 of 84 MB" while it runs, for downloads too. b) no notification, files only move while the app is open | **a.** Android can still pause it. Then it continues later |
| 8 | SYNC3-8: the phone can be paired like the tablet | Only the laptop can start a connection. Phone and laptop works, phone and tablet does not. If both are near, the laptop takes the first one that it finds | a) leave it like that. b) build phone and tablet too | **a** |
| 9 | "Goal done" and "Later" count once per study day (STUDY.md) | Each device remembers this for itself, so it could appear on all three | a) once per day for all devices. b) leave it | **a**, because a quiz now moves between devices more often |
| 10 | SHARE-2: choose the lecture, the last used ones first | There is no share menu yet | a) also offer "New lecture" there, and import several question files one after the other. b) only existing lectures | **a** |
| 11 | Step 3: notes and pen | The button of the pen is read from the screen, without Bluetooth, so it should work. Samsung does not say so clearly | a) try the pen already in step 2. b) in step 3 | **a**, so that a problem is known early. The user only draws a few lines |

### 9.4 Decided by Claude Code, because it is technical

- The branch `phone` starts from `study`, not from `main`, because Study is only there.
- Small changes get their own way and never wait for files (F2).
- A device that was away for more than 14 days no longer holds up tidying. It loses nothing, because the full copy in OneDrive has everything.
- Order of the first download: notes and questions, then what is open right now, then PDFs and pictures, recordings last.
- The device is called "Phone" or "Tablet" by the size of its screen. The layout itself only looks at the available room.
- Sideways, the sidebar stays closed on a phone, also when the width alone would be enough.
- Upright, all fixed tools and "More" fit once the pens are behind one button (NOTE-3).
- An Android hotspot usually counts as mobile data. So a tablet on the hotspot of the phone asks before it sends files, as DATA3-1 says.
