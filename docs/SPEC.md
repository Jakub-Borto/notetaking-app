# Product specification

Working name: **Notetaking App**. Keep the visible name in one constant, because it may change. The Android application ID is `app.notetaking.personal` and cannot change after the first real install, so confirm it with the user through `HUMAN_TODO.md` before that.

One user, three devices: a **Samsung Galaxy Tab S10+** with S Pen (Android), a **Windows laptop** and, since 2027, a **Samsung Galaxy S25 Ultra** (Android). All run the same app with the same menus. What is special about the phone is in [PHONE.md](PHONE.md). English interface. No accounts, sharing, search, ads or analytics.

The clickable prototype in `prototype/index.html` shows every screen. Its drawing, files, syncing and recording are simulated; in the app they are real.

**Words used here.** *Note*: a list of pages. *Lecture*: a special folder for one class. *Quick sync*: direct sync over Wi-Fi inside an open note.

---

## 1. Look

- **UI-1** Always dark, with white pages. No light mode and no setting for it.
- **UI-2** Colors:

| Use | Color |
| --- | --- |
| Sidebar and tab bar | `#14171E` |
| Selected item in sidebar | `#2B3650` |
| Screen background | `#181B23` |
| Cards and dialogs | `#222630` |
| Note toolbar and active tab | `#272C38` |
| Area behind pages | `#0D0F14` |
| Lines and borders | `#343A48` |
| Text / quiet text | `#E8EBF2` / `#A9B2C3` |
| Highlight / text on it | `#8FB0FF` / `#0F1730` |
| Active tool / text on it | `#3A4B78` / `#D9E4FF` |
| Saved check mark | `#7FD3A4` |
| Destructive action | `#FF9B9B` |
| Page / grid lines | `#FFFFFF` / `#DCE4EE` |

- **UI-3** Font: Figtree, bundled. Icons: Lucide, bundled. Include both licenses in the app and the repository.
- **UI-4** Text has a contrast of at least 4.5:1. Touch targets are at least 44 dp.
- **UI-5** Works in landscape and portrait, and in a resized Windows window. When the toolbar does not fit, items move into "More" from the right; pens, eraser, lasso, undo and redo always stay visible.
- **UI-6** Every folder has its own color, chosen from: blue `#8FB0FF`, green `#6FD6A0`, yellow `#FFD23F`, orange `#FFA45C`, red `#FF8585`, pink `#FF92CB`, purple `#C3A2FF`, grey `#A9B2C3`. It shows on the folder icon in the hierarchy and on its card. It is chosen when a folder is created and can be changed from the folder's menu.
- **UI-7** The tab bar and the toolbar are low, together less than 96 dp, so that the page gets the height.
- **UI-8** Nothing works silently. Whatever takes longer than a moment says what it does until it is over, and how far it is where that can be known: importing, copying, files for AI, exports, deleting, restoring, looking for updates and installing them. The message can be hidden, and short messages only cover it for a moment. Things that are over quickly show nothing. A picture or PDF that has not arrived yet says so in its place.

## 2. Getting around

- **NAV-1** Same layout on both devices. Left: "New" button, Home, the hierarchy of folders and lectures, then Bin (with a count), Settings and Help. Center: the contents of the selected place. Top: Back, where you are, the save status and the sync button.
- **NAV-2** The hierarchy shows only folders and lectures, with expand arrows. Notes appear in the center. Expanded folders are remembered.
- **NAV-3** Home shows recent notes with page previews, then the top-level folders. Nothing can be pinned.
- **NAV-4** A folder shows its prompt bar, lectures, subfolders and notes.
- **NAV-5** Every screen except Home has a Back button at the top left that goes **one level up**, whatever was open before: from a note or PDF to its lecture or folder, from there to the folder around it, and at the end to Home. Bin, Settings and Help go to Home. Its label names that place. Android's own Back does the same, after closing what is open on top.
- **NAV-6** Inside a note, **Back and Home are always visible** at the left of the tab bar. Back leaves the note, however many tabs were visited.
- **NAV-7** Inside a note the hierarchy is hidden. The "Folders" button slides it in from the left, over the page. This version also lists the notes in each folder and lecture.
- **NAV-8** Open notes and PDFs are tabs, like in a browser. They can come from any folder or lecture, and each tab shows the note's name and where it is from. "+" opens another note or a PDF of a lecture. Closing a tab never deletes anything. Opening a note that has a tab switches to it. Each device remembers its own tabs.
- **NAV-9** Back, Slides and Sync follow the active tab.
- **NAV-10** "New" offers: note, whiteboard, lecture, folder, import a PDF. New items go into the place you are in.
- **NAV-11** Folders, lectures and notes can be renamed, moved to another folder and deleted. Moving works through a menu with a folder picker, and by dragging in the hierarchy.
- **NAV-12** Hovering the S Pen or mouse over any button for about half a second shows a label that says what it does. The laptop also shows the shortcut. Without a pen, holding a finger on the button shows it. The label never appears while the pen is drawing.
- **NAV-13** Windows shortcuts: Ctrl+S, Ctrl+Z, Ctrl+Y and Ctrl+Shift+Z, Ctrl+C, X and V, Delete, Ctrl+Tab, Ctrl+W, Escape, Ctrl+mouse wheel to zoom.
- **NAV-14** A note that is opened on the laptop starts with the lasso, on the tablet with the pen.
- **NAV-15** On the laptop, notes and PDFs have a scroll bar at the right that is always visible. Pulling its handle goes through the whole note, and pressing next to it goes there at once. Not on whiteboards, and not on the tablet.

## 3. Folders, lectures and prompts

- **ORG-1** Folders hold folders, lectures and notes, nested without a limit.
- **ORG-7** Folders can be put in any order by dragging them in the hierarchy: near the upper or lower edge of another folder a line shows the place between, and on its middle the folder moves inside (NAV-11). It works across folders too. The order syncs and counts everywhere, also on Home. Folders that were never placed come after the placed ones, sorted by name, as do lectures and notes.
- **ORG-2** A lecture belongs to a folder and holds notes, slide PDFs, recordings and AI notes, as many of each as the user wants. All four are on one screen. Several files can be chosen at once, and a tip says how. Below them are the quiz and the flashcards of the lecture (see `docs/STUDY.md`).
- **ORG-3** Any folder or lecture can have its own prompts, written by the user: for notes, for quiz and flashcards, and for more questions. One window shows all three. Each has a short text and can have an MD file with long instructions (AI-8).
- **ORG-4** A lecture or folder without a prompt uses the closest one above it, for each of the three on its own. Prompts are never combined. A text and its file are one prompt: a lecture with only its own file does not use the text from above. Moving an item changes which prompt applies.
- **ORG-5** An item with its own prompt shows a speech-bubble icon in the hierarchy and on its card. Only its own prompt counts, not an inherited one. Pressing the icon on a card opens the prompt.
- **ORG-6** The prompt bar says whose prompt applies ("Prompt from: Algebra") and offers "Edit prompt" or "Add own prompt". It speaks of the prompt for notes, and says in one more line where those for questions come from when there are any. Saving an empty prompt removes it.

## 4. Pages

All positions are stored in content coordinates that never move, in hundredths of a millimeter. Each page has a rectangle that says which part of that space it shows.

- **PAGE-1** Every page is white with a grid of 5 mm squares. The grid is fixed to the content, not to the page edge.
- **PAGE-2** Four page types, which can be mixed in one note:
  - **A4:** 210 × 297 mm.
  - **Endless A4:** 210 mm wide. It grows down by itself when something is written near the bottom. It is one page without any lines across it. Only the PDF export can split it into A4 pages (PDF-7).
  - **Custom size:** starts as A4 and can be resized.
  - **Slide:** one slide from a PDF, with space around it. Default space: about 31 mm left and right, 6 mm above, 100 mm below. Shown at a slide width of about 143 mm.
- **PAGE-3** Custom and slide pages, except the pages of an imported PDF (PDF-12), can be resized **in all directions**: every edge and every corner has a handle. The opposite edge stays in place on screen while dragging. A label shows the size in millimeters. The handles are small squares of 2 mm that belong to the page: they get larger and smaller with it when zooming. A larger invisible area around them makes them easy to take hold of. Handles also work with arrow keys on the laptop.
- **PAGE-4** Every slide page has its own spacing. A slide page **can never become smaller than its slide**: the edge stops at the slide, so the slide is never cut off.
- **PAGE-5** When a page gets smaller, what falls outside is deleted at the moment the handle is released, not while dragging:
  - **Ink and drawn shapes** are cut at the edge. Only the part outside is deleted.
  - **Images and typed text boxes** stay as long as any part is still visible. They are deleted once they are completely outside.
- **PAGE-6** One undo brings back the page size and everything that was deleted. If something was deleted, a short message says so and has an Undo button.
- **PAGE-7** A page can be changed between A4, endless and custom from the note's menu. PAGE-5 and PAGE-6 apply.
- **PAGE-8** Adding pages: a button at the end of the note, or pulling up past the end. It adds the same type as the last page, always as large as a new page of that type (a custom page begins as A4 again), or the next slide after a slide page. A second button offers all four types. Pages are never added on their own.
- **PAGE-9** Pages can be reordered in the page overview, copied within and between notes, and deleted to the bin.
- **PAGE-10** The "Pages" button shows an overview with previews in the right proportions. Pressing one jumps to it.
- **PAGE-11** A small label shows "Page 3 of 6".
- **PAGE-12** A new note asks for a name and the first page type. Instead of a page type, it can be a whiteboard (PAGE-15).
- **PAGE-13** While a page is resized, its width and height snap to those of the other pages in the note and to A4. The label then says what the size is equal to. It only pulls within a small distance, and the "Snap" button turns it off.
- **PAGE-14** An endless page has a small plus button that sits exactly on its lower edge, half on the page and half below it. On the page only the button itself reacts, so that one can write next to it. It gets larger and smaller with the page when zooming. It makes the page longer by as much as writing near the end does, half an A4 page. Undo takes it back. Growing by itself while writing near the end (PAGE-2) stays.
- **PAGE-15** A whiteboard is a note of its own kind: one surface without edges, with the same grid, pens and tools as pages, but no slides and no other pages.
  - It moves in every direction and can be zoomed out much further than pages. From far away the grid gets wider.
  - It opens with everything on it in view. A bar shows the zoom, and "Show everything" brings everything into view again.
  - Previews, the PDF export and the files for AI show the part that has something on it, as one page. A PDF is made smaller if it would be longer than 5 meters.
  - "Without edges" means 50 meters in every direction from the middle.

## 5. Slides and PDFs

- **PDF-1** Import a PDF into a lecture. The original file is never modified.
- **PDF-2** **A new note of type "Slides" starts with no pages.** The slide panel opens and the user chooses which slides to add. Outside a lecture, the panel first asks for a PDF.
- **PDF-3** The slide panel shows previews of all slides. "Add" inserts that slide as its own page after the current page. Slides already in the note are marked. "Add all slides" adds the rest in order.
- **PDF-4** If a lecture has several PDFs, the panel lets the user choose one.
- **PDF-5** The user can **write and draw on the slide itself** and in the space around it. Ink stays in place on the slide when the space changes.
- **PDF-6** "Import a PDF" outside of a lecture opens the whole PDF as a note, with one page per PDF page in its own size.
- **PDF-7** "Export PDF" in every note: file name, whole note, this page or chosen pages, with or without the grid, and "split endless pages into A4 pages" when there are any. That is off at first.
- **PDF-8** In an exported PDF every page keeps its own size, so sizes can be mixed. Ink and text are vector, and the original PDF pages keep their quality and selectable text.
- **PDF-9** After export the tablet opens the share menu and the laptop asks where to save.
- **PDF-10** Password-protected or damaged PDFs give a clear message, not an error pop-up.
- **PDF-11** PDF viewer: pressing slides or AI notes in a lecture opens them in a tab next to the notes, only for reading. To write on slides, they are added to a note (PDF-3, PDF-12). Scrolling, zooming, fitting to the width and "Page 3 of 12", nothing else. Each tab remembers its place until it is closed. A PDF that has not arrived yet says so and opens by itself.
- **PDF-12** "Add a page" also offers "Import a PDF as pages": every page of the PDF becomes a page at the end of the note. The user chooses "Fit to the other pages", which makes them as wide as the page before, or "Keep the size of the PDF". After that the size is fixed: these pages have no handles and keep their type. One undo removes all of them.

## 6. Pen and tools

- **INK-1** Writing is as smooth as Samsung Notes or better. Drawing follows the 120 Hz screen, uses low-latency rendering and motion prediction, and never waits for anything else.
- **INK-2** S Pen pressure controls line thickness while writing. **Only the resulting thickness is stored**, never the pressure, so no setting can change existing ink. Settings has a sensitivity slider, from an even line to a strong difference, with a test area. It starts light.
- **INK-3** Several saved pens in the toolbar, each with its own color and thickness, shown under the icon. Pressing the active pen again edits it. Changes only affect new ink. Start with black, blue and red.
- **INK-4** The eraser removes only the ink it touches, so a line erased in the middle becomes two pieces. Adjustable size.
- **INK-5** Holding the S Pen button erases. The previous tool returns only after the button was let go and the pen has also left the screen. While the eraser is chosen or the button is held, a circle shows what will be erased, also while the pen hovers. The right mouse button does the same on the laptop.
- **INK-6** On the tablet the pen draws, one finger scrolls, two fingers zoom, and palms never leave marks. Fingers never draw.
- **INK-7** The laptop draws with the mouse at an even thickness. It can stay simple, but tablet ink must look the same on both devices and in PDFs.
- **INK-8** Undo and redo are always visible in the toolbar, faded when there is nothing to do. They cover everything on the pages: ink, erasing, shapes, moving, pasting, text, images, adding, deleting, reordering and resizing pages.
- **INK-9** Each note has its own undo history. It covers only what was done on this device, survives switching tabs, and lasts until the app is closed.
- **INK-10** Quick shapes: draw a line, triangle, rectangle, square, circle or ellipse, then hold the pen still for about half a second. It becomes a clean shape. As long as the pen stays down, the shape follows it: the end of a line goes where the pen goes, and other shapes grow or shrink at the corner next to the pen. It snaps to nothing, except that a line gets a straight angle (OBJ-7). One undo brings back the original stroke.
- **INK-11** Laser pointer: a tool that draws a bright red line for explaining something. It stays for one and a half seconds after the pen lifts and then fades slowly, within two seconds. When the pen touches the page again before everything is gone, all of it lights up again. It is only on this screen: never saved, synced, exported or part of undo.

## 7. Lasso, shapes and snapping

- **OBJ-1** Nothing on a page moves unless it was selected with the lasso first. The only exception is a text box that is open for typing (TXT-5).
- **OBJ-2** The lasso selects any mix of ink, shapes, images and text boxes. A selection can be moved, resized, rotated, copied, cut, pasted (also to another page or note) and deleted.
- **OBJ-3** Copying a selection also puts a picture of it on the system clipboard, for other apps.
- **OBJ-4** The shapes panel has: basic shapes and many kinds of triangles; polygons, stars and arrows; axes and 3D solids; "My shapes". Pick one and drag to place it. A placed shape can be reshaped by its corners after selecting it.
- **OBJ-5** "My shapes": a lasso selection can be saved as a reusable shape. These sync between devices.
- **OBJ-6** Shape sets are data, so new sets can be added without changing other code.
- **OBJ-7** Snapping, on by default, has one toolbar button:
  - It is for what is already there: moving, resizing, turning and reshaping a selection, and the size of a page (PAGE-13).
  - Drawing never snaps to other things: neither lines and shapes from the panel, nor quick shapes, nor handwriting.
  - A straight line snaps to multiples of 45 degrees while it is drawn, when it is within 4 degrees: lines and arrows from the panel, and a line from holding the pen still (INK-10). With snapping off it goes exactly where the pen goes. *(Asked for by the user 2026-12-31. Before, drawing never snapped at all.)*
  - Turning snaps to every 45 degrees, and so does the end of a line that is reshaped.
  - Moved, resized and reshaped objects snap to the edges and centers of images, text boxes, shapes, slides and the page, also when those are scrolled out of view. Of the page before and the page after, the left edge, middle and right edge count. What is on the screen wins: something that is scrolled away only counts where nothing in view is close enough. A thin guide shows what they align with.
  - It only pulls within a small distance, so any other angle or position is still possible.
- **OBJ-8** Shapes and lines are never linked to each other.
- **OBJ-9** On the tablet, holding a finger still on the page shows a "Paste" button right there. It pastes what was copied with the lasso, a picture or text from another app. Text becomes a new text box. It goes away when the pen writes, the page is moved or another tool is picked.
- **OBJ-10** "Duplicate" is in the bar of a selection, and Ctrl+D on the laptop. It puts a copy one square of the grid to the right and down, or to another side where the page ends, never exactly onto the original. The copy is selected and can be moved at once. It is one step for undo, and the clipboard stays as it is. *(Asked for by the user 2026-12-31.)*

## 8. Text and images

- **TXT-1** Typed text lives in boxes that can be placed anywhere. There is no flowing document text. The box is only visible while typing in it; afterwards only the text is seen, and the paper behind it shows through, also in PDFs. Bold, italic, size, color and lists (TXT-4) are enough.
- **TXT-2** Pressing a text box with the text tool edits it. While it is open, it can be moved and resized (TXT-5).
- **TXT-3** Autosave while typing: at the latest half a second after the last key, and always when leaving the box or the app. Someone who types without a pause is saved every 1.5 seconds.
- **TXT-4** Lists and indentation as in Word: bullet points, numbers, letters and arrows. Enter begins the next item, Enter in an empty item goes back a level or ends the list, and Backspace after the marker removes it. Tab goes one level deeper with another marker (• ◦ › and 1. a. i.), Shift+Tab goes back. Without a list, Tab at the start of a line indents it, and elsewhere it leaves a gap. "- " and "* " begin a list, and numbers always count through. Further lines of an item begin below its first word. The tablet has buttons for all of it. Ctrl+B and Ctrl+I make text bold and italic.
- **TXT-5** An open text box has a frame. Its dots change the size: the sides make it wider or narrower, top and bottom taller or shorter, and the corners both, when there is room for them. The letters keep their size, and the lines break anew. A box is never shorter than its text, and it grows while typing. Dragging the frame or the round handle below it moves the box, and at least a part of it stays on the page. Both snap (OBJ-7), work with finger, pen and mouse, and each is one step for undo. Dragging inside the box still selects text. The dots are zoomed with the page. *(Asked for by the user 2026-12-31.)*
- **IMG-1** Insert images from a file, the gallery, the camera (tablet), drag and drop (laptop) and the clipboard. Ctrl+V places the image at the pointer or in the middle of the view.
- **IMG-2** The image appears within half a second. The original is stored once and never changed.

## 9. Lecture tools

- **REC-1** The app does not record. It has no permission for the microphone. (Until version 0.12 the tablet could record. The user records with other apps.)
- **REC-2** Nothing that was recorded before is lost: all recordings stay, and one that an older version could not finish, because of a crash or an empty battery, still comes into its lecture.
- **REC-3** Import existing audio files on both devices. Pressing a recording opens the player: play and pause, 10 seconds back and forward, and speeds from 0.5 to 2. On the laptop the space bar and the left and right arrow keys do the same.
- **REC-4** No transcripts.
- **REC-6** The player shows the real sound waves of 30 seconds, with the time every five seconds. The place that is heard is in the middle, and the waves glide past it while it plays. Dragging moves them like a tape, for exact places, and pressing goes there. Only this part of the file is read, when it is needed, so that long recordings open at once: first the place that is heard, then what is around it, and a message while something visible is still being read. A part that is needed is read to its end, also when the recording goes on meanwhile. The recording also plays when its waves cannot be read.
- **REC-7** Below is the timeline of the whole recording, a plain line with a dot. What was heard already is blue. Pressing or dragging goes to that place, with its time above the finger or the mouse.
- **REC-5** Every stroke stores when it was written, for a possible later feature. Do not build that feature.
- **AI-1** "Get files for AI" in a lecture asks which of the three prompts is wanted, shows it, and chooses the files that fit. The user can change them: notes, slides, recordings, AI notes. What belongs to questions is in `docs/STUDY.md`, section 6.
- **AI-2** It copies the prompt to the clipboard and prepares the files: notes, slides and AI notes as PDF, recordings as audio. AI notes from before they were PDFs are text files. Endless pages stay one page. When a chosen note has one, "Split endless pages into A4 pages" can be turned on.
- **AI-3** The laptop puts **one zip** into the user's Downloads folder, never replaces one that is there, and shows it in the Explorer. Nothing else is left over. The user asked for this on 2027-01-01. It is the only place outside the app folder that is used without asking where to save. The tablet and the phone open the share menu with the files, or with one zip. A dialog lists the next steps.
- **AI-4** PDFs over 100 pages are split, because Claude looks at pictures only in PDFs of up to 100 pages. If there would be more than 20 separate files, notes are combined first. Claude accepts at most 20 files per chat.
- **AI-5** Without any prompt, the user can write one and choose where to save it, or continue with just the files.
- **AI-6** AI notes are PDFs that the user adds to a lecture with "Add PDF". They are kept apart from the user's own notes and open in the viewer (PDF-11). They can be renamed, moved and deleted. Text notes from earlier versions of the app stay: they are shown formatted (Markdown, tables, code and formulas) and can be edited.
- **AI-7** The app needs no API key and never contacts an AI service, with one exception: Claude Haiku grades open answers in Study, when the user has added a key for it (GRADE-1 in [STUDY.md](STUDY.md)).
- **AI-8** Each of the three prompts can have one MD or TXT file of up to 500 KB, in UTF-8. It is added, replaced and removed in the window for prompts, and is on all devices like the text. "Get files for AI" adds it to the files unchanged and under its own name. What is copied is the user's text, if there is one, and a sentence that tells Claude to open this file and do what it says. For questions, the fixed part of the app follows (MAKE-4).
- **DROP-1** On the laptop, files can be dragged from the Explorer or the desktop into an open lecture. While they are over the window, the boxes where they belong light up: PDFs "Slides" and "AI notes", audio files "Recordings", zips "Quiz" and "Flashcards". The box under the mouse lights up more. A box that is out of sight is scrolled into view. *(Asked for by the user 2027-01-02.)*
- **DROP-2** The box where they are let go is where they go, also several at once. A window first names the files, the box and the lecture, and nothing is added before "Add to Slides" is pressed. It also names files of another kind, which are left out. Zips with questions have their own check, which names the file and asks too, one after the other.
- **DROP-3** Next to the boxes nothing is guessed: a message says where the files belong. Only questions find their boxes themselves (IMP-1 in [STUDY.md](STUDY.md)).

## 10. Saving, status, history and the bin

- **SAVE-1** Autosave is always on. Every finished stroke and edit is saved on the device at once.
- **SAVE-2** The Save button (Ctrl+S) saves immediately, confirms it, and marks a point in version history.
- **SAVE-3** A small status line always says where the work is, without covering the page:

| Text | Meaning |
| --- | --- |
| Saving to device… | An edit is being saved |
| Saved on this device | Safe here, not in OneDrive yet |
| Saving to OneDrive… 12 of 48 | Uploading. Without numbers when it is only one small thing |
| Sending files… 3 of 17, 45 of 120 MB | Uploading pictures, PDFs or recordings. "Getting files…" for the other direction |
| Saved to OneDrive at 20:31 | Uploaded and confirmed |
| Getting notes… 12 of 48 | Downloading |
| Up to date | Nothing left to send or get |
| Offline, saved on this device | Uploads when the internet is back |
| Couldn't reach OneDrive. Your notes are safe on this device. | With "Try again" |

Short states must not flicker while writing. Pressing the line shows details, such as which notes are waiting and when each device last synced.

- **SAVE-4** Version history per note: Save presses, before every sync that brought changes, and the start of each writing session. Any point can be previewed and restored. Restoring is itself undoable and deletes nothing.
- **SAVE-5** One local backup a day, of which the newest is kept, and one before every update and migration, of which the last 3 are kept. Damage that is found while the app runs is repaired with them at the next start, also without internet. The daily backups for going back are in OneDrive (BACK-1 to BACK-9 in [PHONE.md](PHONE.md)).
- **SAVE-6** "Export everything" in Settings: the folder structure with PDFs, text files, original images, slides and recordings, plus the ink as documented JSON.
- **BIN-1** Deleting a page, note, lecture or folder moves it to the bin **on all devices**.
- **BIN-2** Restoring puts it back in its original place on both devices. A page returns to its position in its note. If the original place is gone, it is restored too.
- **BIN-3** After 30 days it is permanently deleted from both devices and from the app's OneDrive folder. The bin shows the days left. Deleted pages show a preview and the note's name. After the clock of a device has jumped by more than a week, nothing is deleted for good for one more day, because the clock may be wrong.
- **BIN-4** If another device had new work in the item that the deleting one did not know, that work goes into the bin with it, and a window on that device asks what to do (SYNC3-9).
- **BIN-5** If a device was offline for more than 30 days and has new work in an item that was deleted for good meanwhile, the item returns to the bin for another 30 days, and the same window asks (SYNC3-9).
- **BIN-6** Single strokes, images and text boxes do not go to the bin. Undo and version history bring them back.
- **BIN-7** "Delete permanently" at every item and "Empty bin" delete without waiting for the 30 days, on both devices. Both ask once, because it cannot be undone, and they delete exactly what the question was about. While changes from the other device are missing, nothing is deleted and a message says so. New work of the other device in such an item brings it back into the bin (BIN-5).

## 11. Sync

### OneDrive

- **SYNC-1** OneDrive is always the main sync and backup, in the app's own folder. The app only asks for access to that folder.
- **SYNC-2** On start, all notes sync. The user can work at once, and a note that is opened goes first, with its pictures, also when it is opened while others are on their way.
- **SYNC-3** Entering a folder, lecture or note checks OneDrive for changes to it. The local version shows immediately and new content is added a moment later.
- **SYNC-4** Every screen with notes has one sync button. It always works both ways: it is called "Sync all" everywhere and always syncs everything in the app, wherever it is pressed. The files of the open note go first. There is no separate button for getting notes. *(Changed by the user 2027-01-02.)*
- **SYNC-5** Automatic uploads: about 30 seconds after the last change, and at least every 2 minutes while writing. With quick sync on: every 5 minutes and when leaving the app. New notes, lectures and files start uploading right away.
- **SYNC-6** Without internet, changes wait on the device and upload later. Nothing is ever lost because of a failed or interrupted sync.
- **SYNC-7** Only changes are sent, never a whole note because of one stroke. Files are sent once. Interrupted large uploads continue where they stopped.
- **SYNC-8** A connection on which nothing moves for 25 seconds is given up, and the next try uses a new one. A dead connection never holds up later syncs. Slow connections that still move are not cut.
- **SYNC-9** A pressed sync button says at once that it works and what it is doing (checking, sending, getting 3 of 10), and after 8 seconds without an answer it says that too. The button turns meanwhile. At the end it always says how it went: what was sent and added, or why it did not work (no internet, no answer, busy, full, sign in again, error). "Details" shows the time of the last complete sync and the exact problem, which can be copied.
- **SYNC-10** The folder of the app can be copied, moved, or replaced by an older copy, and nothing is lost. A copy becomes a device of its own as soon as the app notices, and its changes never take the place of others.
- **SYNC-11** What was deleted or damaged in the OneDrive folder from outside is sent again by any device that still has it. As long as changes that another device has reported are missing, the app says so and never shows "Up to date".
- **SYNC-12** Sending and getting show how far they are, in the status line, in the message of a pressed sync button and in the details: "Saving to OneDrive… 12 of 48", "Sending files… 3 of 17, 45 of 120 MB", with a bar. A single stroke stays "Saving to OneDrive…". Tidying up in OneDrive is shown too. Closing the laptop app in the middle of a larger transfer asks first: keep it open, close when it is done, or close now and continue next time.
- **SYNC3-2** A device that is off for days or weeks does not slow down the others, and does not stop them from tidying up in OneDrive. When it comes back, it gets everything, keeps its own new work, and brings back nothing that was deleted.
- **SYNC3-6** Notes, questions and answers sync first and never wait for files. What the user looks at comes next, then PDFs and pictures from small to large, and recordings last. Files continue after an interruption.
- **SYNC3-9** Something was deleted on one device, while another one had new work in it that the first one did not know. A window on that second device says what was deleted, where and when, and what is new, with "Show" (only for reading), "Keep deleted" and "Restore". Closing it is the same as "Keep deleted". Several things are one list. It never appears while the pen is down, while typing or during a quiz. Answers alone are no new work.
- **SYNC3-10** Files of things that were deleted for good stay in OneDrive until every device knows that they were deleted, at most 30 days. In the app they are gone at once.

### Combining changes

- **MERGE-1** The app compares individual changes, not whole notes. A newer note never replaces an older one that has its own new work.
- **MERGE-2** New ink, images, text boxes, pages and notes from both devices are all kept.
- **MERGE-3** Anything erased or deleted on one device also disappears on the other. Syncing never brings it back.
- **MERGE-4** If both devices moved or resized the same object, the most recent change wins.
- **MERGE-5** If several devices edited the same text box, all versions are kept side by side, marked with their device. "Choose version" keeps one or all. A text box deleted on one device but edited on another stays. This also holds while a text is being edited: a version that arrives meanwhile is not replaced.
- **MERGE-6** If one device made a page smaller while the other wrote outside the new edge, the new writing is kept and the page grows to include it.
- **MERGE-7** If two folders were moved into each other, the later move is ignored.
- **MERGE-8** Before a sync adds anything to a note, a version history point is made.
- **MERGE-9** After a sync button was pressed inside a note and brought changes to it, a dialog says what was added and whether a text box needs a choice, with "Go back to before". Automatic syncs only show a small message, never a dialog.
- **MERGE-10** **The user's own test case:** they write on the tablet and the laptop at the same time, without quick sync. They sync the tablet, then the laptop. The laptop then has everything from both, including deletions. After the tablet syncs again, both are identical.

### Quick sync

- **QS-1** Direct sync between tablet and laptop over the same Wi-Fi or hotspot. No server and no internet needed.
- **QS-2** The switch is in the note toolbar and turns it on or off for the whole app.
- **QS-3** It works **only inside a note that both devices already have**. It carries strokes, shapes, images, text boxes, pages with their size and type, and which slides are where.
- **QS-4** Everything else goes through OneDrive only: new notes, folders, lectures, PDFs, recordings, AI notes, prompts, colors, the bin.
- **QS-5** Finished strokes and edits are sent as they happen. They arrive in under one second. Large images may follow a moment later. Sending unfinished strokes live is not needed.
- **QS-6** If a slide's PDF is missing on the other device, its page says "Slide 12, waiting for OneDrive" and still shows the ink.
- **QS-7** Devices are paired once: the laptop shows a QR code and the tablet scans it. All traffic is encrypted with a key that only the two devices have. A paired device can be removed.
- **QS-8** If the devices cannot reach each other, the app says so quietly and OneDrive takes over with its normal pace. University Wi-Fi may block this; a phone hotspot is the known way around it.
- **QS-9** Do not build an internet relay.

## 12. Errors

This matters a lot to the user, who will copy errors to Claude Code to fix them.

- **ERR-1** Every unexpected error opens a **big pop-up** with the exact error. The prototype shows it under Settings → Error pop-up.
- **ERR-2** It contains, in this order:
  - what failed, in plain words, and whether the notes are safe
  - the exact exception type and message, with the complete stack trace including causes, in a scrollable, selectable box
  - what the app was doing, the screen, the app version and build, the operating system, the device model, the exact time, and the last 50 technical events
- **ERR-3** Buttons: **Copy error** (everything, as text), **Save report** (a text file), **Try again** where that makes sense, and Close.
- **ERR-4** If the app crashes completely, the error is written to disk first, and the pop-up appears at the next start. This includes errors on background threads, errors in native code and "app not responding" on Android, as far as the system reports them.
- **ERR-5** The same error repeated shows one pop-up with a counter, not many. A pop-up never appears while the pen is down; it waits until the stroke is finished.
- **ERR-6** Reports never contain note content, prompts, file contents, keys or sign-in data. File and note names are replaced by IDs.
- **ERR-7** Settings has "Recent errors", with the last 100 reports, and "Test the error pop-up", which causes a real test error.
- **ERR-8** Expected problems are handled without this pop-up: offline, OneDrive busy, sign-in expired, disk full, a damaged PDF. Each has a plain message that says what happened, whether the notes are safe and what to do next.

## 13. Settings and help

- **SET-1** OneDrive (connect, status, sign out), Keys and IDs, Paired devices, Pens and S Pen button (with pressure sensitivity and test area), Drawing detail, Storage, Export everything, Recent errors, Updates, Licenses.
- **SET-2** **Keys and IDs:** a field for the Microsoft application (client) ID, with "Test connection". Values are encrypted on the device using Windows DPAPI or Android Keystore, together with the OneDrive sign-in and the pairing key. After saving, only the last 4 characters are shown. They never appear in the code, builds, logs or error reports.
- **SET-3** Storage shows how much notes, slides and recordings use.
- **SET-4** Drawing detail: Sharpest (default), Balanced, Fastest. Each device has its own. *(The default was Balanced until the user asked for more detail on 2026-12-31.)*
- **SET-5** If notes have not synced for 3 days, a message says so and warns that uninstalling the tablet app deletes unsynced notes.
- **HELP-1** One searchable help page, and a short tip the first time a feature is used. Tips can be dismissed and never cover the page while writing.
- **HELP-2** First start: connect OneDrive (paste the ID, sign in) or skip it and use the app offline.

## 14. Installing and updating

- **INST-1** Windows: one folder with everything in it, no installer. It contains the app and a `data` folder with notes, files, settings, logs and temporary files. It can be moved. Deleting it removes the app completely. Only one instance runs at a time.
- **INST-2** If the folder is inside a OneDrive folder, warn and suggest moving it, because syncing a live database can damage it.
- **INST-3** Android: a signed APK. All data is in the app's private storage.
- **INST-4** Both are built by GitHub Actions and published on the Releases page of the public code repository.
- **INST-5** The app checks for new versions at start and once a day, downloads them in the background and shows "Update ready". The user decides when to install. On the tablet, it also reminds of Samsung's Auto Blocker, which stops updates from outside the stores.
- **INST-6** An update never touches `data`. Notes are backed up first. If the new version does not start, Windows returns to the previous one, and "Go back to previous version" is available in Settings.
- **INST-7** Downloads are verified before installing.
- **INST-8** Development builds use a different application ID, name and data folder, so they never touch real notes.
- **INST-9** After an update, the app says once that it worked and which version is running now.

## 15. Speed

Measured on release builds. Starting targets:

| What | Target |
| --- | --- |
| Open the app to a usable Home | under 1 s |
| Open a note with 100 pages, first page visible | under 0.3 s |
| A blurred page becomes sharp | under 0.1 s |
| Paste a 12-megapixel image, something visible | under 0.5 s |
| Save a finished stroke | under 50 ms, same in a 500-page note |
| Quick sync of 200 strokes, end to end | under 1 s |
| Pen frames on time at 120 Hz | at least 99% |

- **PERF-1** The pen is measured on a page with 5,000 strokes while a sync and a PDF export run.
- **PERF-2** Only the current page, the one above and the one below are kept in RAM at full quality. They are drawn once, reused, and updated only where something changed.
- **PERF-3** Pages are drawn in tiles. Large pages keep only the visible tiles and a ring around them. Only strokes near the view are looked up, through a spatial index.
- **PERF-4** Every page has a small preview stored on the device. A page or tile that is not ready shows its preview, blurred. The user can write on it at once.
- **PERF-5** Level of detail: when zoomed out or scrolling fast, strokes and images are simplified according to the setting. When movement stops or gets slow, everything is sharp. Stored ink, exports and the stroke being written are never simplified.
- **PERF-6** Leaving a note saves it, then removes it from RAM. If saving fails, it stays in RAM and the user is told.

## 16. Usability check

Check every screen against Nielsen's heuristics before calling it done, and record the result in `docs/usability.md`:

1. **System status:** saving, syncing, offline and the active tool are always visible.
2. **Real world:** familiar words such as folder, lecture and slide. No technical terms outside the error pop-up.
3. **Control:** undo, redo, bin, version history, and cancel on anything that takes over a second.
4. **Consistency:** same icons, names and order on both devices, standard Windows shortcuts.
5. **Error prevention:** autosave, palm rejection, protected slides, warnings about unsynced notes.
6. **Recognition:** previews, recent notes, visible pens, prompt icons, labels on unclear icons.
7. **Efficiency:** S Pen button, shortcuts, saved pens, one-press slides.
8. **Minimalism:** only writing tools in the toolbar, the rest under "More".
9. **Recovery:** messages say what happened, whether notes are safe and what to do.
10. **Help:** first-time tips and a searchable help page.

## 17. Not now

Do not build: search, highlighter, ruler, flowing text, handwriting recognition, transcripts, sharing or collaboration, an internet relay, blank, lined or dotted paper, Cornell pages, light mode, app lock, iPhone, Mac or web versions.

Design the page and shape code so that paper types can be added later without a rewrite, but write no code for them.

Quizzes, flashcards and the Study module are part of the app. They are described in `docs/STUDY.md`, with their own requirement IDs. Its section 17 says what does not belong to them.
