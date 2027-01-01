# Changes

The text of a version is shown in the app when the update is ready.

## 3.3.0

On the tablet and the phone, turn off Samsung's Auto Blocker before you install this, and turn it on again afterwards.

- On the laptop, drag files from the Explorer or the desktop straight into a lecture. The boxes where they belong light up: PDFs "Slides" and "AI notes", audio "Recordings", zips "Quiz" and "Flashcards". Let go on a box, also with several files at once. A window then lists them and asks before they are added.
- The sync button is called "Sync all" on every screen and always says that it syncs everything, wherever you press it.
- Old daily backups on a device are removed at every start. Each device keeps only its newest one, and three from before updates. The others are in OneDrive.

## 3.2.1

On the tablet and the phone, turn off Samsung's Auto Blocker before you install this, and turn it on again afterwards.

- "Reset progress" now also starts today's work again at 0. Until now, what you had done before the reset stayed at 100%, and everything else was shown as "extra".
- Questions that you practiced before you started a lecture in Study no longer make a list of their own, such as "2 of 2". They are part of the list of that lecture.
- On a slow device, the version "Before writing" of a note could already have your first new strokes in it.

## 3.2.0

On the tablet and the phone, turn off Samsung's Auto Blocker before you install this, and turn it on again afterwards.

- Each of the three prompts can now have an MD file with long instructions, next to the short text. Press "Edit prompt", then "Add MD file".
- "Get files for AI" puts that file into the zip, and the copied prompt tells Claude to open it and do what it says.
- The file is on all your devices, like the prompt itself. Update all of them: an older version keeps the file, but does not show it.
- "Export everything" now also contains the prompts for questions and the MD files.
- The app no longer tells Claude that the slides and your own notes count more than the AI note. If you want that, write it in your prompt or its MD file.
- Every example in the prompt for questions now has real sources, so Claude leaves them out less often.
- A Haiku key that was entered right after the start could look as if it was not there until the next start.

## 3.1.1

On the tablet and the phone, turn off Samsung's Auto Blocker before you install this, and turn it on again afterwards.

- "Get files for AI" on the laptop now makes one zip in your Downloads folder. Until now you got every file twice, in a folder inside the app.
- Endless pages stay one page in the files for AI and in "Export PDF". "Split endless pages into A4 pages" can still be turned on in both.

## 3.1.0

On the tablet, turn off Samsung's Auto Blocker before you install this, and turn it on again afterwards. Update the laptop and the tablet before you use the app on the phone.

- The app fits a phone, upright and sideways, with everything that the tablet can do except quick sync.
- A backup in OneDrive once a day, for all devices together. "Restore a backup" in Settings goes back to one of the last days or to about a week ago, on all devices, and can be undone.
- Without Wi-Fi, the app asks before it sends or gets recordings, PDFs and large pictures, and before it downloads an update. "Wait for Wi-Fi" sends them by itself later. A hotspot counts as mobile data.
- Large files go on when the app is in the background or the screen is off, with a notification while they move.
- Notes, questions and answers sync at once now, also while a large file is on its way.
- On the tablet and the phone, you can share recordings, PDFs and question files from other apps into a lecture.
- When something was deleted on one device while another one had new work in it, a window there asks: "Show", "Keep deleted" or "Restore".
- Files that you delete for good stay in OneDrive until every device knows it, at most 30 days. In the app they are gone at once.
- When three devices changed the same text box, all versions stay until you choose, and each says which device it is from.
- Each device keeps one daily backup of its own instead of seven. The others are in OneDrive now.
- Fixed: on the upright tablet, the name of a lecture could disappear from the top.
- Fixed: the keyboard could cover the text box you are typing in.

## 3.0.0

On the tablet, turn off Samsung's Auto Blocker before you install this, and turn it on again afterwards.

- Fixed: when one of your devices was off for longer, the other one sent a full copy of all notes to OneDrive with every sync. Nothing was lost, but it was slow and used a lot of data. Now it only sends what is new.
- A device that was away for more than two weeks no longer holds up tidying in OneDrive. When it comes back, it gets everything and keeps its own new work.
- This prepares the app for a third device, your phone. Please don't install it on the phone yet.

## 2.0.3

On the tablet, turn off Samsung's Auto Blocker before you install this, and turn it on again afterwards.

- An open text box has a frame: drag its dots to make it wider, narrower, taller or shorter, and drag the frame or the round handle below it to move it. No lasso needed.
- With "Snap" on, a line from the shapes or from holding the pen still becomes exactly level, upright or diagonal (every 45 degrees) when it is close to that.
- New: "Duplicate" for what you selected with the lasso, also with Ctrl+D. The copy lies right next to it and can be moved at once.
- Sharper writing: after a flick, handwriting could stay simplified for seconds although the page seemed still. "Sharpest" is the standard for "Drawing detail" now, on both devices, and the other two are finer than before.
- Fixed: when moving something, "Snap" often lined it up with things scrolled far away instead of what is next to it. What you see on the screen wins now.
- Fixed: when the plus or minus of the daily goal was pressed twice quickly, one press could get lost.

## 2.0.2

On the tablet, turn off Samsung's Auto Blocker before you install this, and turn it on again afterwards.

- The progress tables in Study can show the quiz, the flashcards, or both combined, also the time. Time from before this update is only in "Combined", because it was not saved separately.
- You can go on practicing when everything for today is done: "Practice" in Study takes all questions or flashcards of the subject again.
- The way your study time is stored changes. The app makes a backup before that.
- Fixed: when quick sync stopped just while the tablet answered the laptop, an error window opened ("Socket is closed").

## 2.0.1

On the tablet, turn off Samsung's Auto Blocker before you install this, and turn it on again afterwards.

- "Quiz" and "Flashcards" in a lecture each have their own "Import". One prompt still makes both, but Claude gives you two files now. Files with both that you already have still work: each button takes only its own kind.
- "Imports" of the quiz and of the flashcards are separate too, so you can remove one without the other.
- "..." on the quiz and on the flashcards has "Delete all". It empties only that box, and you can undo it.
- Study is always on Home, also before a lecture is in it.
- Fixed: after quick changes one after the other, Study could go on showing the numbers from before the last one.

## 2.0.0

On the tablet, turn off Samsung's Auto Blocker before you install this, and turn it on again afterwards.

Update both devices before you import questions for the first time. An older version removes files from OneDrive that it does not know.

- New: quizzes and flashcards for your lectures. Choose "Quiz and flashcards" in "Get files for AI", give Claude the prompt and the files, and press "Import questions" in the lecture. "More questions" adds new ones later, and your progress stays.
- New: Study shows what to repeat today. Mark a folder as a subject and press "Add to Study" in its lectures. You see what is known and learned, and can set a goal of minutes per day.
- New: Claude Haiku can grade open answers. This needs your own key from Anthropic, in Settings under "Keys and IDs", on each device. Without a key you compare your answer yourself.
- Formulas in AI notes and questions are drawn like in LaTeX.
- Questions and progress are part of the sync, the backups and "Export everything".
- The way your notes are stored changes. The app makes a backup before that.
- Fixed on the tablet: if the file with your notes is ever damaged, the app now keeps it and brings your notes back from the last backup, as it already did on the laptop. Before, Android deleted the damaged file and the app started empty.
- Fixed: if an old copy of the app folder was put back or copied to another place, and OneDrive had lost or damaged files as well, both devices could say "Up to date" and still differ. The app now notices this, and both end up with everything.
- Fixed: very rarely, the code for pairing both devices could not be read from a photo.

## 1.0.0

On the tablet, turn off Samsung's Auto Blocker before you install this, and turn it on again afterwards.

- An open text box has a frame: drag its dots to make it wider, narrower, taller or shorter, and drag the frame or the round handle below it to move it. No lasso needed.
- With "Snap" on, a line from the shapes or from holding the pen still becomes exactly level, upright or diagonal (every 45 degrees) when it is close to that.
- New: "Duplicate" for what you selected with the lasso, also with Ctrl+D. The copy lies right next to it and can be moved at once.
- Sharper writing: after a flick, handwriting could stay simplified for seconds although the page seemed still. "Sharpest" is the standard for "Drawing detail" now, on both devices, and the other two are finer than before.
- Fixed: when moving something, "Snap" often lined it up with things scrolled far away instead of what is next to it. What you see on the screen wins now.
- Fixed on the tablet: if the file with your notes is ever damaged, the app now keeps it and brings your notes back from the last backup, as it already did on the laptop. Before, Android deleted the damaged file and the app started empty.
- Fixed: if an old copy of the app folder was put back or copied to another place, and OneDrive had lost or damaged files as well, both devices could say "Up to date" and still differ. The app now notices this, and both end up with everything.
- Fixed: very rarely, the code for pairing both devices could not be read from a photo.
- Fixed: when quick sync stopped just while the tablet answered the laptop, an error window opened.

## 0.15.3

On the tablet, turn off Samsung's Auto Blocker before you install this, and turn it on again afterwards.

- The plus button of endless pages sits right on the edge now, half on the page and half below it.
- A changed setting, such as snapping, counts at once in an open note, also while the device is busy saving.

## 0.15.2

On the tablet, turn off Samsung's Auto Blocker before you install this, and turn it on again afterwards.

- A lecture takes as many notes, slides, recordings and AI notes as you like, and you can choose several files at once. That worked before, but nothing said how: hold the first file on the tablet, or hold Ctrl on the laptop.
- Fixed on the tablet: after jumping in a recording that plays, the sound waves often stayed empty. Now they always come, first the place you hear, then the rest, and the player says while it is still reading.
- The plus button of endless pages hangs below the edge of the page now, not on it, so you don't press it by accident.
- The plus button and the blue squares get larger and smaller with the page when you zoom.

## 0.15.1

On the tablet, turn off Samsung's Auto Blocker before you install this, and turn it on again afterwards.

- The plus button of endless pages is much smaller and equally large at every zoom.
- "New note" in folders and lectures also offers a whiteboard.
- Everything from 0.15.0 is in it: a scroll bar on the laptop, you see how far OneDrive and everything else is, the pictures of the open note come first, and no more grey boxes in the small pictures on Home.

## 0.15.0

On the tablet, turn off Samsung's Auto Blocker before you install this, and turn it on again afterwards.

- The laptop has a scroll bar at the right of notes and PDFs. It is always visible: pull it, or press anywhere next to it.
- You see how far OneDrive is, in both directions: how many of how many, how many megabytes, and a bar.
- Nothing works silently any more. Importing, files for AI, exports, looking for updates, restoring and deleting say what they do until they are done.
- Closing the laptop app while a lot is still being sent asks first. It can also close by itself when it is done.
- The pictures of the note you open are fetched first. Those that have not arrived yet say so.
- Fixed: the small pictures of notes on Home sometimes kept grey boxes in the place of images.
- The timeline of a recording is a simple line now. Only the 30 seconds that you see are read, so the sound waves of long recordings are there at once.

## 0.14.0

On the tablet, turn off Samsung's Auto Blocker before you install this, and turn it on again afterwards.

- The player for recordings also shows the real sound waves of the 30 seconds around the place you hear, above the timeline of the whole recording. Drag them to find an exact place.
- Fixed on the laptop: jumping in a recording before pressing Play went back to the beginning, and at its end a recording began again instead of stopping.

## 0.13.0

On the tablet, turn off Samsung's Auto Blocker before you install this, and turn it on again afterwards.

- Recordings have a proper player: real sound waves as the timeline that you can press and drag, 10 seconds back and forward, and speeds from 0.5 to 2.
- The app no longer records by itself. All your recordings stay, and you can still import them.
- The plus button of endless pages adds as much as writing near the end does.
- Pages of an imported PDF keep the size you chose.
- A new custom page always begins as A4.
- The blue squares for resizing a page are only half as large, and look the same at every zoom.
- Slides open for reading right away, like AI notes. To write on them, add them to a note.

## 0.12.0

Install this on both devices before you use a whiteboard. On the tablet, turn off Samsung's Auto Blocker before you install it, and turn it on again afterwards.

- New: whiteboards. Under "New", "Whiteboard" makes a note without edges that you can move and write on in every direction. "Show everything" brings back all you have written.
- Put your folders in any order: drag one between two others in the list on the left. On the tablet, hold it first.
- Back now goes one level up, for example from a note to its lecture and then to the folder, instead of to what was open before.

## 0.11.0

On the tablet, turn off Samsung's Auto Blocker before you install this, and turn it on again afterwards.

- AI notes are now PDFs: press "Add PDF" in a lecture. Text you pasted earlier is still there.
- PDFs open in a tab next to your notes, just for reading. For slides, press "Read it".
- The bin has "Delete permanently" for every item, and "Empty bin".
- "Import a PDF as pages" when you add a page: every page of the PDF becomes a page of your note, as wide as your other pages or in its own size.
- The size of a page snaps to your other pages and to A4 while you change it.
- Drawing lines and shapes no longer snaps. Moving and resizing with the lasso still does.
- Endless pages have no dashed lines any more, and a big plus button at the lower edge that makes them longer.

This version also makes it much harder to lose notes:

- If the app's folder was copied, or an old copy was put back, new notes could stay on one device while it said "Up to date". Such a copy now counts as a device of its own.
- If something in the OneDrive folder was deleted or damaged from outside, your devices now send it again. Until then the app says that something is missing.
- Text is now also saved while you type without a pause.
- If both devices change the same text box or AI note at the same time, a version that arrives while you type is no longer replaced.
- A damaged notes file that is found while the app runs is repaired at the next start.
- A wrong clock on a device can no longer empty the bin early.

## 0.10.2

- Fixed: after a short loss of the Wi-Fi, syncing could be stuck for many minutes.
- The sync button now shows what it is doing, whether OneDrive answers, and how it went. "Details" shows the exact problem.

## 0.10.1

On the tablet, turn off Samsung's Auto Blocker before you install this: Settings, "Security and privacy", "Auto Blocker". Turn it on again afterwards. From this version on, "Update ready" reminds you of it.

- Hold the pen still after drawing a line or shape, and it now follows your pen until you lift it, with snapping.
- Snapping also works with things that are scrolled away and with the pages before and after.
- Text boxes show only their text when you are not typing in them.
- Hold a finger on the page to paste drawings, pictures and text there. On the laptop, Ctrl+V also pastes text.
- New laser pointer next to the lasso: what you draw disappears by itself, and lights up again when you keep drawing.
- Lists like in Word: bullet points, numbers, letters and arrows. Enter continues, Tab and Shift+Tab change the level, "- " begins a list. On the tablet, press the list button.
- On the laptop, notes open with the lasso.
- The tab bar and the toolbar are lower, so you see more of the page.

## 0.9.1

The first update that arrives by itself. After every update, the app now tells you once that it worked.

## 0.9.0

First version for real notes.
