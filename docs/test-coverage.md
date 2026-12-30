# Which tests cover which requirement

Made by `python scripts/gen-coverage.py`. Do not edit by hand.


## UI

| Requirement | Tests |
| --- | --- |
| UI-1 Always dark, with white pages. No light mode and no setting for it. | RequirementsTest: the colors of the SPEC, always dark, with enough contrast |
| UI-2 Colors: | RequirementsTest: the colors of the SPEC, always dark, with enough contrast |
| UI-3 Font: Figtree, bundled. Icons: Lucide, bundled. Include both licenses in the app and … | RequirementsTest: font, icons and libraries come with their licenses |
| UI-4 Text has a contrast of at least 4.5:1. Touch targets are at least 44 dp. | RequirementsTest: the colors of the SPEC, always dark, with enough contrast<br>RequirementsTest: everything that can be pressed is large enough for a finger and has a name |
| UI-5 Works in landscape and portrait, and in a resized Windows window. When the toolbar … | MenusTest: nothing is cut off in portrait and in small windows<br>StudyImportTest: the lecture page fits on the tablet, upright and across, and in a small window |
| UI-6 Every folder has its own color, chosen from: blue #8FB0FF, green #6FD6A0, yellow … | MenusTest: pictures of every place<br>MenusTest: creating a folder, a lecture and a note where the user is<br>MenusTest: renaming, coloring, prompts and moving |
| UI-7 The tab bar and the toolbar are low, together less than 96 dp, so that the page gets … | WritingTest: the tab bar and the toolbar leave most of the height to the page |
| UI-8 Nothing works silently. Whatever takes longer than a moment says what it does until it … | ProgressUiTest: work that takes longer stays visible until it is over, short work shows nothing<br>ProgressUiTest: importing, files for AI and the big export say what they do and how far they are<br>ProgressUiTest: a picture that has not arrived says so in its place, and a PDF shows what OneDrive does |

## NAV

| Requirement | Tests |
| --- | --- |
| NAV-1 Same layout on both devices. Left: "New" button, Home, the hierarchy of folders and … | MenusTest: pictures of every place |
| NAV-2 The hierarchy shows only folders and lectures, with expand arrows. Notes appear in the … | NavigationTest: names are sorted the way people count<br>MenusTest: tabs and open folders are remembered |
| NAV-3 Home shows recent notes with page previews, then the top-level folders. Nothing can be … | NavigationTest: recent notes are the ones changed last, without the bin<br>MenusTest: pictures of every place<br>MenusTest: a note without a folder is on Home under Recent and under Notes |
| NAV-4 A folder shows its prompt bar, lectures, subfolders and notes. | RequirementsTest: a folder shows its prompt, lectures, subfolders and notes |
| NAV-5 Every screen except Home has a Back button at the top left that goes one level up, … | NavigationTest: Back goes one level up each time, whatever was open before<br>NavigationTest: Bin, Settings and Help go to Home<br>MenusTest: Back, Home and tabs |
| NAV-6 Inside a note, Back and Home are always visible at the left of the tab bar. Back … | NavigationTest: Back leaves the note however many tabs were visited, and the tabs stay<br>NavigationTest: a note opened right after the start goes back to its folder<br>MenusTest: Back, Home and tabs |
| NAV-7 Inside a note the hierarchy is hidden. The "Folders" button slides it in from the … | RequirementsTest: folders slide in over a note, and Back, Slides and Sync belong to the open tab |
| NAV-8 Open notes and PDFs are tabs, like in a browser. They can come from any folder or … | NavigationTest: opening a note that has a tab switches to it, and closing the active tab shows its neighbour<br>NavigationTest: a PDF has a tab like a note<br>MenusTest: Back, Home and tabs<br>MenusTest: tabs and open folders are remembered<br>PdfScreenTest: PDFs and notes are tabs next to each other, and each keeps its place |
| NAV-9 Back, Slides and Sync follow the active tab. | PdfScreenTest: PDFs and notes are tabs next to each other, and each keeps its place<br>RequirementsTest: folders slide in over a note, and Back, Slides and Sync belong to the open tab |
| NAV-10 "New" offers: note, whiteboard, lecture, folder, import a PDF. New items go into the … | BoardTest: writing in every direction, far away, and finding everything again<br>MenusTest: creating a folder, a lecture and a note where the user is |
| NAV-11 Folders, lectures and notes can be renamed, moved to another folder and deleted. … | MenusTest: renaming, coloring, prompts and moving<br>MenusTest: a folder can be dragged in the hierarchy |
| NAV-12 Hovering the S Pen or mouse over any button for about half a second shows a label that … | LectureToolsTest: a lecture says once how several files are chosen<br>MenusTest: hovering for half a second shows what a button does, with the shortcut on the laptop<br>By hand: Labels under a hovering S Pen: `scripts/try_menus.py` |
| NAV-13 Windows shortcuts: Ctrl+S, Ctrl+Z, Ctrl+Y and Ctrl+Shift+Z, Ctrl+C, X and V, Delete, … | WritingTest: Ctrl+Tab, Ctrl+W, zoom, and undo that belongs to each note |
| NAV-14 A note that is opened on the laptop starts with the lasso, on the tablet with the pen. | WritingTest: the laptop starts with the lasso and the tablet with the pen |
| NAV-15 On the laptop, notes and PDFs have a scroll bar at the right that is always visible. … | ProgressUiTest: the scroll bar of a note is always there, and pulling it goes through the whole note<br>ProgressUiTest: it stays when everything fits, is missing on a whiteboard, and PDFs have it too<br>ProgressUiTest: the tablet has no scroll bar |

## ORG

| Requirement | Tests |
| --- | --- |
| ORG-1 Folders hold folders, lectures and notes, nested without a limit. | GraphTest: a new folder reaches the other device although the connection went silent in between<br>MenusTest: creating a folder, a lecture and a note where the user is |
| ORG-7 Folders can be put in any order by dragging them in the hierarchy: near the upper or … | SqlStoreTest: folders in any order, in one step, and new ones come after them by name<br>SqlStoreTest: what an older version kept without understanding it counts after the update<br>ScenarioTest: both devices change the order of folders, and a folder that moves away loses its place<br>MenusTest: a folder is dragged between two others, and the line shows where it goes |
| ORG-2 A lecture belongs to a folder and holds notes, slide PDFs, recordings and AI notes, as … | LectureToolsTest: a lecture takes several notes, slides, recordings and AI notes, one by one and several at once<br>LectureToolsTest: a lecture says once how several files are chosen<br>MenusTest: creating a folder, a lecture and a note where the user is |
| ORG-3 Any folder or lecture can have its own prompts, written by the user: for notes, for … | MenusTest: renaming, coloring, prompts and moving |
| ORG-4 A lecture or folder without a prompt uses the closest one above it, for each of the … | NavigationTest: the closest prompt above applies, and prompts are never combined |
| ORG-5 An item with its own prompt shows a speech-bubble icon in the hierarchy and on its … | MenusTest: renaming, coloring, prompts and moving |
| ORG-6 The prompt bar says whose prompt applies ("Prompt from: Algebra") and offers "Edit … | MenusTest: renaming, coloring, prompts and moving |

## PAGE

| Requirement | Tests |
| --- | --- |
| PAGE-1 Every page is white with a grid of 5 mm squares. The grid is fixed to the content, not … | RequirementsTest: a white page with a grid of 5 mm that belongs to the content |
| PAGE-2 Four page types, which can be mixed in one note: | ScenarioTest: an endless page grows when something is written near the bottom<br>PdfScreenTest: an endless page has no lines across it<br>SlidesTest: choosing slides one by one and all at once, and writing on them<br>WritingTest: an endless page grows while writing near its end |
| PAGE-3 Custom and slide pages, except the pages of an imported PDF (PDF-12), can be resized … | ScenarioTest: resizing from every edge and corner cuts, keeps and brings back<br>PdfScreenTest: the squares for resizing are zoomed with the page, on custom pages and on slides<br>WritingTest: dragging an edge cuts, one undo brings everything back |
| PAGE-4 Every slide page has its own spacing. A slide page can never become smaller than its … | ScenarioTest: a slide can never be cut off<br>SlidesTest: a slide page stops at the slide, keeps the ink in place, and the next page is the next slide |
| PAGE-5 When a page gets smaller, what falls outside is deleted at the moment the handle is … | InkTest: ink is cut exactly at the page edge<br>ScenarioTest: resizing from every edge and corner cuts, keeps and brings back<br>ScenarioTest: an image stays while any part of it is visible<br>WritingTest: dragging an edge cuts, one undo brings everything back |
| PAGE-6 One undo brings back the page size and everything that was deleted. If something was … | ScenarioTest: resizing from every edge and corner cuts, keeps and brings back<br>WritingTest: dragging an edge cuts, one undo brings everything back |
| PAGE-7 A page can be changed between A4, endless and custom from the note's menu. PAGE-5 and … | WritingTest: adding, changing, copying, reordering and deleting pages |
| PAGE-8 Adding pages: a button at the end of the note, or pulling up past the end. It adds the … | PdfScreenTest: a custom page begins as A4 also after a changed one, and the next PDF page looks like the others<br>PdfScreenTest: behind the last endless page the plus and the buttons below it never cover each other<br>SlidesTest: a slide page stops at the slide, keeps the ink in place, and the next page is the next slide<br>WritingTest: adding, changing, copying, reordering and deleting pages |
| PAGE-9 Pages can be reordered in the page overview, copied within and between notes, and … | ScenarioTest: positions between others always exist and never repeat<br>WritingTest: adding, changing, copying, reordering and deleting pages |
| PAGE-10 The "Pages" button shows an overview with previews in the right proportions. Pressing … | WritingTest: adding, changing, copying, reordering and deleting pages |
| PAGE-11 A small label shows "Page 3 of 6". | WritingTest: adding, changing, copying, reordering and deleting pages |
| PAGE-12 A new note asks for a name and the first page type. Instead of a page type, it can be … | RequirementsTest: a whiteboard can be chosen for a new note in a folder and in a lecture<br>RequirementsTest: a new note asks for a name and the first page |
| PAGE-13 While a page is resized, its width and height snap to those of the other pages in the … | EditLogicTest: page sizes pull only when they are near, and never into the slide<br>PdfScreenTest: a page that is resized snaps to the width of the other pages and to A4<br>PdfScreenTest: a changed setting counts at once in an open note, also while the disk is busy |
| PAGE-14 An endless page has a small plus button that sits exactly on its lower edge, half on … | PdfScreenTest: the plus button sits half on an endless page and half below it, is zoomed with it, and makes it longer<br>PdfScreenTest: behind the last endless page the plus and the buttons below it never cover each other |
| PAGE-15 A whiteboard is a note of its own kind: one surface without edges, with the same grid, … | ScenarioTest: nothing changes the size of a whiteboard, and work from both devices is on it<br>BoardTest: writing in every direction, far away, and finding everything again<br>BoardTest: the board looks the same far from the middle, and the grid gets wider from far away<br>BoardTest: moving with the mouse wheel and pulling never adds a page or ends<br>BoardTest: pictures, PDFs and files show what is on the board<br>BoardTest: the lasso, text and copying from a page to a board<br>RequirementsTest: a whiteboard can be chosen for a new note in a folder and in a lecture |

## PDF

| Requirement | Tests |
| --- | --- |
| PDF-1 Import a PDF into a lecture. The original file is never modified. | GraphTest: pictures and PDFs reach the other device unchanged, over a bad connection<br>ProgressTest: copying a large file in tells how far it is, up to the end<br>PdfTest: the original file is never changed<br>SlidesTest: choosing slides one by one and all at once, and writing on them |
| PDF-2 A new note of type "Slides" starts with no pages. The slide panel opens and the user … | PdfScreenTest: keeping the size, fitting to a custom page, and an empty note<br>SlidesTest: choosing slides one by one and all at once, and writing on them<br>SlidesTest: outside a lecture the panel asks for a PDF, and several PDFs can be chosen from |
| PDF-3 The slide panel shows previews of all slides. "Add" inserts that slide as its own page … | SlidesTest: choosing slides one by one and all at once, and writing on them |
| PDF-4 If a lecture has several PDFs, the panel lets the user choose one. | SlidesTest: outside a lecture the panel asks for a PDF, and several PDFs can be chosen from |
| PDF-5 The user can write and draw on the slide itself and in the space around it. Ink stays … | SlidesTest: choosing slides one by one and all at once, and writing on them |
| PDF-6 "Import a PDF" outside of a lecture opens the whole PDF as a note, with one page per … | SlidesTest: writing on a whole PDF gives one page per PDF page in its own size |
| PDF-7 "Export PDF" in every note: file name, whole note, this page or chosen pages, with or … | BoardTest: pictures, PDFs and files show what is on the board<br>SlidesTest: the export dialog with all its choices |
| PDF-8 In an exported PDF every page keeps its own size, so sizes can be mixed. Ink and text … | PdfTest: slides keep their direction, crop box, size and text, with vector ink on top<br>PdfTest: typed text can be selected, also Greek letters, and images are included<br>PdfTest: an empty bullet is only an outline, and what follows is filled again<br>PdfTest: 200 pages with ink<br>PdfTest: photos that a camera stored sideways are recognized<br>SlidesTest: the exported PDF looks the same as the screen |
| PDF-9 After export the tablet opens the share menu and the laptop asks where to save. | SlidesTest: the export dialog with all its choices |
| PDF-10 Password-protected or damaged PDFs give a clear message, not an error pop-up. | PdfTest: protected and damaged files give a plain message<br>PdfScreenTest: a damaged PDF gives a message and adds nothing<br>SlidesTest: a damaged PDF gives a message and no error pop-up |
| PDF-11 PDF viewer: pressing slides or AI notes in a lecture opens them in a tab next to the … | NavigationTest: a PDF has a tab like a note<br>PdfScreenTest: AI notes are a PDF that opens in a tab, and the file stays as it is<br>PdfScreenTest: PDFs and notes are tabs next to each other, and each keeps its place<br>PdfScreenTest: scrolling and zooming with mouse, keys and buttons<br>PdfScreenTest: one finger scrolls and two fingers zoom on the tablet<br>PdfScreenTest: pages of different sizes, the slides of a lecture, and Back<br>PdfScreenTest: a PDF that is still on its way says so and opens by itself |
| PDF-12 "Add a page" also offers "Import a PDF as pages": every page of the PDF becomes a page … | PdfScreenTest: a PDF becomes pages that fit to the other pages, and one undo takes them back<br>PdfScreenTest: keeping the size, fitting to a custom page, and an empty note<br>PdfScreenTest: a custom page begins as A4 also after a changed one, and the next PDF page looks like the others |

## INK

| Requirement | Tests |
| --- | --- |
| INK-1 Writing is as smooth as Samsung Notes or better. Drawing follows the 120 Hz screen, … | NoAllocationTest: drawing a stroke creates no objects while the pen is down<br>By hand: Smoothness on the 120 Hz screen: the user, pen tests 1 to 4 on the tablet |
| INK-2 S Pen pressure controls line thickness while writing. Only the resulting thickness is … | InkTest: the packed format returns exactly the same points<br>InkTest: version 1 of the ink format stays readable<br>InkTest: more pressure gives a thicker line and sensitivity 0 an even one |
| INK-3 Several saved pens in the toolbar, each with its own color and thickness, shown under … | WritingTest: writing with every pen, undo and redo<br>WritingTest: pressing the active pen again changes it, and existing ink stays |
| INK-4 The eraser removes only the ink it touches, so a line erased in the middle becomes two … | InkTest: erasing the middle of a line leaves two pieces with unchanged thickness<br>InkTest: the eraser also finds a long line between two distant points<br>InkTest: erasing works on a stroke that was moved and scaled<br>WritingTest: the eraser and the right mouse button remove only what they touch, as one step |
| INK-5 Holding the S Pen button erases. The previous tool returns only after the button was … | WritingTest: the eraser and the right mouse button remove only what they touch, as one step<br>By hand: S Pen button: the user, pen test 3, and `scripts/try_pen_button.py` |
| INK-6 On the tablet the pen draws, one finger scrolls, two fingers zoom, and palms never … | By hand: Pen, fingers and palm: the user, pen tests 1 to 4, and `scripts/try_writing.py` |
| INK-7 The laptop draws with the mouse at an even thickness. It can stay simple, but tablet … | InkTest: the outline covers the whole stroke without holes, also in tight loops<br>InkTest: the outline has the stored thickness<br>SlidesTest: the exported PDF looks the same as the screen<br>SlidesTest: the tablet, Windows and the PDF show the same page alike |
| INK-8 Undo and redo are always visible in the toolbar, faded when there is nothing to do. … | SqlStoreTest: a new identity in the middle of the work changes nothing that can be seen<br>MergeTest: undo and redo always return to exactly the same state<br>WritingTest: writing with every pen, undo and redo |
| INK-9 Each note has its own undo history. It covers only what was done on this device, … | MergeTest: undo and redo always return to exactly the same state<br>PdfScreenTest: undo never shows a page again that was deleted permanently<br>WritingTest: Ctrl+Tab, Ctrl+W, zoom, and undo that belongs to each note |
| INK-10 Quick shapes: draw a line, triangle, rectangle, square, circle or ellipse, then hold … | EditLogicTest: the end of a held line follows the pen, and its start stays<br>EditLogicTest: held shapes grow at the corner next to the pen, and the opposite corner stays<br>EditLogicTest: a tilted shape stays tilted and keeps its right angles while it is held<br>EditLogicTest: hand-drawn shapes become clean ones, in every size and direction<br>EditLogicTest: handwriting does not become a shape<br>WritingTest: holding still turns a stroke into a clean shape, and one undo brings back the stroke<br>WritingTest: a held line follows the pen exactly and never snaps<br>WritingTest: a held circle grows with the pen, and only resting changes nothing |
| INK-11 Laser pointer: a tool that draws a bright red line for explaining something. It stays … | WritingTest: the laser pointer fades by itself, lights up again and leaves nothing behind |

## OBJ

| Requirement | Tests |
| --- | --- |
| OBJ-1 Nothing on a page moves unless it was selected with the lasso first. | WritingTest: selecting, moving, resizing, turning and deleting |
| OBJ-2 The lasso selects any mix of ink, shapes, images and text boxes. A selection can be … | BoardTest: the lasso, text and copying from a page to a board<br>WritingTest: selecting, moving, resizing, turning and deleting<br>WritingTest: one piece of an erased line can be moved alone<br>WritingTest: copy, cut and paste, also into another note, with a picture for other apps |
| OBJ-3 Copying a selection also puts a picture of it on the system clipboard, for other apps. | WritingTest: copy, cut and paste, also into another note, with a picture for other apps |
| OBJ-4 The shapes panel has: basic shapes and many kinds of triangles; polygons, stars and … | EditLogicTest: every shape can be placed in every direction<br>WritingTest: placing shapes goes exactly where the pen goes, and reshaping a corner snaps |
| OBJ-5 "My shapes": a lasso selection can be saved as a reusable shape. These sync between … | WritingTest: a selection becomes one of My shapes and can be placed |
| OBJ-6 Shape sets are data, so new sets can be added without changing other code. | EditLogicTest: every shape can be placed in every direction |
| OBJ-7 Snapping, on by default, has one toolbar button: | EditLogicTest: lines snap to every 45 degrees but other angles stay possible<br>EditLogicTest: boxes snap to edges and centers of what is near and show a guide<br>EditLogicTest: things on the page before and after pull only to the left, middle and right<br>EditLogicTest: the end of a line can meet another thing and be level at the same time<br>WritingTest: placing shapes goes exactly where the pen goes, and reshaping a corner snaps<br>WritingTest: a held line follows the pen exactly and never snaps<br>WritingTest: things line up with what is scrolled away and with the page before |
| OBJ-8 Shapes and lines are never linked to each other. | RequirementsTest: moving a shape leaves what touches it where it is |
| OBJ-9 On the tablet, holding a finger still on the page shows a "Paste" button right there. … | WritingTest: holding a finger offers to paste a selection, a text or a picture right there |

## TXT

| Requirement | Tests |
| --- | --- |
| TXT-1 Typed text lives in boxes that can be placed anywhere. There is no flowing document … | EditLogicTest: formatting stays with its letters while typing<br>BoardTest: the lasso, text and copying from a page to a board<br>WritingTest: only the text is visible, and what is behind it shows through<br>WritingTest: lists with Tab and Enter, buttons for the tablet, neat lines and the same in a PDF<br>WritingTest: typing, formatting, saving by itself and editing again |
| TXT-2 Pressing a text box with the text tool edits it. Moving it needs the lasso. | WritingTest: typing, formatting, saving by itself and editing again |
| TXT-3 Autosave while typing: at the latest half a second after the last key, and always when … | WritingTest: typing, formatting, saving by itself and editing again<br>WritingTest: typing without any pause is saved while typing |
| TXT-4 Lists and indentation as in Word: bullet points, numbers, letters and arrows. Enter … | EditLogicTest: Enter makes the next item, and an empty item ends the list<br>EditLogicTest: Tab goes one level deeper with another marker, Shift+Tab goes back<br>EditLogicTest: Backspace takes the marker away, and numbers always count through<br>EditLogicTest: a selection becomes a list, changes its kind and becomes text again, and keeps its formatting<br>EditLogicTest: no way of typing breaks a list or loses letters<br>PdfTest: an empty bullet is only an outline, and what follows is filled again<br>WritingTest: lists with Tab and Enter, buttons for the tablet, neat lines and the same in a PDF |

## IMG

| Requirement | Tests |
| --- | --- |
| IMG-1 Insert images from a file, the gallery, the camera (tablet), drag and drop (laptop) … | ProgressUiTest: the small picture of a page has its images in it, also when one arrives later<br>WritingTest: an image from a file and from the clipboard, stored unchanged |
| IMG-2 The image appears within half a second. The original is stored once and never changed. | GraphTest: pictures and PDFs reach the other device unchanged, over a bad connection<br>SyncKillTest: killing both apps during imports and syncs loses nothing<br>SpeedUiTest: an image with 12 megapixels appears quickly<br>WritingTest: an image from a file and from the clipboard, stored unchanged |

## REC

| Requirement | Tests |
| --- | --- |
| REC-1 The app does not record. It has no permission for the microphone. (Until version 0.12 … | RequirementsTest: no recording, no transcripts, and every stroke knows when it was written<br>By hand: `scripts/try_player.py` checks that the installed app has no permission for the microphone |
| REC-2 Nothing that was recorded before is lost: all recordings stay, and one that an older … | LectureToolsTest: a recording that an older version could not finish still comes into its lecture |
| REC-3 Import existing audio files on both devices. Pressing a recording opens the player: … | PlayTest: playing, seeking and speed on the laptop, without a sound<br>LectureToolsTest: importing and playing with seeking and speed |
| REC-4 No transcripts. | RequirementsTest: no recording, no transcripts, and every stroke knows when it was written |
| REC-6 The player shows the real sound waves of 30 seconds, with the time every five seconds. … | AiPlanTest: loudness becomes waves that show quiet lectures too<br>PlayTest: sound waves of WAV, M4A and MP3 files<br>PlayTest: thirty seconds out of the middle of an hour are there at once<br>LectureToolsTest: the sound waves of 30 seconds, dragged like a tape and pressed<br>LectureToolsTest: on a slow device the sound waves also appear when the place is changed again and again while it plays<br>LectureToolsTest: one part that could not be read once does not end the sound waves<br>LectureToolsTest: a recording shorter than 30 seconds<br>LectureToolsTest: a recording whose sound cannot be read still plays |
| REC-7 Below is the timeline of the whole recording, a plain line with a dot. What was heard … | LectureToolsTest: the timeline is a line that can be pressed and dragged |
| REC-5 Every stroke stores when it was written, for a possible later feature. Do not build … | ProgressTest: copying a large file in tells how far it is, up to the end<br>RequirementsTest: no recording, no transcripts, and every stroke knows when it was written |

## AI

| Requirement | Tests |
| --- | --- |
| AI-1 "Get files for AI" in a lecture asks which of the three prompts is wanted, shows it, … | LectureToolsTest: files for AI with a prompt, without one, and what is missing |
| AI-2 It copies the prompt to the clipboard and prepares the files, both as a zip and … | AiPlanTest: AI notes are PDFs, split like others and combined under their own name<br>AiPlanTest: two things with the same name do not overwrite each other<br>BoardTest: pictures, PDFs and files show what is on the board<br>LectureToolsTest: files for AI with a prompt, without one, and what is missing |
| AI-3 The laptop then opens the folder with the files. The tablet opens the share menu. A … | LectureToolsTest: files for AI with a prompt, without one, and what is missing |
| AI-4 PDFs over 100 pages are split. If there would be more than 20 separate files, notes … | AiPlanTest: long PDFs are split at 100 pages without losing one<br>AiPlanTest: with more than 20 files notes are combined first<br>AiPlanTest: AI notes are PDFs, split like others and combined under their own name<br>PdfTest: joining and splitting keeps every page |
| AI-5 Without any prompt, the user can write one and choose where to save it, or continue … | LectureToolsTest: files for AI with a prompt, without one, and what is missing |
| AI-6 AI notes are PDFs that the user adds to a lecture with "Add PDF". They are kept apart … | LectureToolsTest: Markdown, tables, code and formulas are understood<br>LectureToolsTest: a version of an AI note that arrives while it is being edited is not replaced<br>LectureToolsTest: an AI note from before they were PDFs can still be read, edited, renamed and deleted<br>PdfScreenTest: AI notes are a PDF that opens in a tab, and the file stays as it is<br>PdfScreenTest: a damaged PDF gives a message and adds nothing |
| AI-7 The app never contacts an AI service and needs no API key. | RequirementsTest: the app talks to Microsoft and the releases page only |

## SAVE

| Requirement | Tests |
| --- | --- |
| SAVE-1 Autosave is always on. Every finished stroke and edit is saved on the device at once. | KillTest: killing the app at any moment loses nothing that was shown as saved<br>SampleData: saving a stroke takes the same short time in a note with 500 pages<br>SqlStoreTest: a change that never reached the disk leaves no gap that others would wait for<br>SqlStoreTest: what was written is there after opening again<br>SqlStoreTest: writing waits until the disk has everything<br>SqlStoreTest: a failed write changes nothing and can be repeated<br>SqlStoreTest: a change whose number is taken is reported and never silently dropped<br>WelcomeTest: parts of the screen never read from notes that are being closed<br>WritingTest: writing with every pen, undo and redo<br>WritingTest: typing without any pause is saved while typing |
| SAVE-2 The Save button (Ctrl+S) saves immediately, confirms it, and marks a point in version … | WritingTest: saving marks a point, and going back restores exactly that and can be undone |
| SAVE-3 A small status line always says where the work is, without covering the page: | StatusTest: the status line says exactly what the SPEC lists<br>SyncUiTest: a sync that did not work says why, with details to copy<br>WelcomeTest: pressing the status shows what waits and when the devices synced |
| SAVE-4 Version history per note: Save presses, before every sync that brought changes, and … | SqlStoreTest: the operations of a note at an earlier time can be read back<br>RestoringTest: going back to any point restores exactly that state, and undo exactly the newer one<br>WritingTest: saving marks a point, and going back restores exactly that and can be undone |
| SAVE-5 Local backups every day and before every update and migration. Keep the last 7 daily … | OldFormatsTest: every older database opens and shows exactly the same<br>SqlStoreTest: daily backups keep the last seven and are complete<br>SqlStoreTest: a damaged database is kept, restored from the backup and completed from what can be read<br>SqlStoreTest: damage that is found while the app runs is repaired at the next start<br>SqlStoreTest: a file that is not a database at all does not stop the start |
| SAVE-6 "Export everything" in Settings: the folder structure with PDFs, text files, original … | BoardTest: pictures, PDFs and files show what is on the board<br>WelcomeTest: export everything keeps the folders and every kind of content |

## BIN

| Requirement | Tests |
| --- | --- |
| BIN-1 Deleting a page, note, lecture or folder moves it to the bin on both devices. | NavigationTest: when the open place is deleted the app goes to the closest folder that is left<br>ScenarioTest: a note deleted on one device and edited on the other is in the bin on both, with the new work<br>MenusTest: deleting and restoring a lecture with its notes |
| BIN-2 Restoring puts it back in its original place on both devices. A page returns to its … | NavigationTest: something whose folder is gone for good appears at the top level<br>MenusTest: deleting and restoring a lecture with its notes |
| BIN-3 After 30 days it is permanently deleted from both devices and from the app's OneDrive … | SyncTest: what was deleted for good also disappears from OneDrive<br>SqlStoreTest: a stroke that arrived before its page is gone too when the note is deleted for good<br>SqlStoreTest: a wrong clock does not empty the bin<br>StudyStoreTest: after 30 days a question is gone, and restoring before brings back its progress<br>ScenarioTest: a stroke that arrived before its page is gone too when the note is deleted for good<br>ScenarioTest: a purged note is gone on both devices |
| BIN-4 If the other device was still editing the item, that new work goes into the bin with … | SyncTest: this device says so when something it was writing in was deleted on the other one<br>ScenarioTest: a note deleted on one device and edited on the other is in the bin on both, with the new work<br>SyncUiTest: automatic syncs only show a small message |
| BIN-5 If a device was offline for more than 30 days and has new work in a deleted item, the … | StudyStoreTest: a new answer does not bring back a deleted lecture, but new questions do<br>ScenarioTest: new work in something that was permanently deleted brings it back into the bin |
| BIN-6 Single strokes, images and text boxes do not go to the bin. Undo and version history … | RequirementsTest: a deleted stroke does not go to the bin, and undo brings it back |
| BIN-7 "Delete permanently" at every item and "Empty bin" delete without waiting for the 30 … | SqlStoreTest: deleting for good without waiting removes only that, and only when it is certain<br>PdfScreenTest: one thing is deleted permanently, after a question, and the rest stays<br>PdfScreenTest: emptying the bin takes exactly what the question was about<br>PdfScreenTest: undo never shows a page again that was deleted permanently |

## SYNC

| Requirement | Tests |
| --- | --- |
| SYNC-1 OneDrive is always the main sync and backup, in the app's own folder. The app only … | GraphTest: listing, reading, writing and deleting, with several pages of names<br>OldOpFilesTest: operation files of every earlier version can be read<br>SyncTest: a new device gets everything, also when old changes are only left in a snapshot<br>SqlStoreTest: a snapshot in portions gives an empty database everything<br>By hand: The real OneDrive: HUMAN_TODO.md |
| SYNC-2 On start, all notes sync. The user can work at once, and a note that is opened goes … | GraphTest: changes go up by themselves after a pause, and an interrupted sync tries again<br>ProgressTest: the pictures of the note on the screen come first, also when it is opened while others are on their way |
| SYNC-3 Entering a folder, lecture or note checks OneDrive for changes to it. The local … | SyncUiTest: every place has its own sync button, and entering a place looks for changes |
| SYNC-4 Every screen with notes has one sync button. It always works both ways: "Sync all" on … | SyncUiTest: every place has its own sync button, and entering a place looks for changes |
| SYNC-5 Automatic uploads: about 30 seconds after the last change, and at least every 2 … | GraphTest: changes go up by themselves after a pause, and an interrupted sync tries again |
| SYNC-6 Without internet, changes wait on the device and upload later. Nothing is ever lost … | ChaosTest: old copies, twins, an emptied or damaged OneDrive and lost devices lose nothing<br>GraphTest: a file that exists is never replaced by accident<br>GraphTest: limits, full storage, no connection and an expired sign-in are told apart<br>SyncKillTest: killing both apps during imports and syncs loses nothing<br>SyncTest: a quiet sync sends nothing, and one stroke does not send the note again<br>SyncTest: a device that has not received the changes yet keeps their files alive, a removed one does not<br>SyncTest: random work with a network that fails at any moment |
| SYNC-7 Only changes are sent, never a whole note because of one stroke. Files are sent once. … | GraphTest: a large upload continues where it stopped, also after the app was closed<br>GraphTest: an answer that got lost and a forgotten upload are handled<br>GraphTest: a download continues where it stopped<br>SyncKillTest: killing both apps during imports and syncs loses nothing<br>SyncTest: a quiet sync sends nothing, and one stroke does not send the note again |
| SYNC-8 A connection on which nothing moves for 25 seconds is given up, and the next try uses … | GraphTest: a connection that went silent is given up soon, and the next try works<br>GraphTest: a new folder reaches the other device although the connection went silent in between<br>GraphTest: a slow connection that still moves is not given up<br>UpdateTest: a check on a dead connection ends soon, and the next one works |
| SYNC-9 A pressed sync button says at once that it works and what it is doing (checking, … | GraphTest: pressing the button cuts off a sync that is stuck, and works at once when OneDrive answers again<br>SyncTest: damaged or deleted changes are never called up to date, and come back with the next sync of their device<br>SyncUiTest: a pressed sync button says at once what happens, and at the end how it went<br>SyncUiTest: a sync that did not work says why, with details to copy |
| SYNC-10 The folder of the app can be copied, moved, or replaced by an older copy, and nothing … | ChaosTest: old copies, twins, an emptied or damaged OneDrive and lost devices lose nothing<br>SqlStoreTest: a copied folder becomes a device of its own, and moving it loses nothing<br>SqlStoreTest: a new identity in the middle of the work changes nothing that can be seen<br>SqlStoreTest: changes with this device's name that it does not know show that these notes are an old copy |
| SYNC-11 What was deleted or damaged in the OneDrive folder from outside is sent again by any … | ChaosTest: old copies, twins, an emptied or damaged OneDrive and lost devices lose nothing<br>SyncTest: damaged or deleted changes are never called up to date, and come back with the next sync of their device |
| SYNC-12 Sending and getting show how far they are, in the status line, in the message of a … | GraphTest: an upload tells how far it is, also within a part and for smaller files<br>ProgressTest: sending many changes counts up, and a single stroke stays a short word<br>ProgressTest: pictures and recordings show how many and how many megabytes, in both directions<br>ProgressTest: tidying up in OneDrive is not silent either<br>ProgressUiTest: the status line, the message and the details show how far sending is<br>ProgressUiTest: closing in the middle of a large upload asks first, a small one does not |

## MERGE

| Requirement | Tests |
| --- | --- |
| MERGE-1 The app compares individual changes, not whole notes. A newer note never replaces an … | SyncTest: random work with a network that fails at any moment<br>SqlStoreTest: the database and the simulator always agree<br>StudyStoreTest: the database and the simulator agree about Study too<br>MergeTest: two devices always end up identical<br>MergeTest: three devices always end up identical<br>MergeTest: wrong clocks change nothing about it<br>ScenarioTest: the same changes arriving twice, by quick sync and OneDrive, appear once<br>ScenarioTest: wrong clocks lose nothing |
| MERGE-2 New ink, images, text boxes, pages and notes from both devices are all kept. | MergeTest: two devices always end up identical |
| MERGE-3 Anything erased or deleted on one device also disappears on the other. Syncing never … | InkTest: parts erased on both devices are all gone, in any order<br>ScenarioTest: erased on one device and moved on the other stays erased<br>ScenarioTest: what one device erased never comes back through the other |
| MERGE-4 If both devices moved or resized the same object, the most recent change wins. | ScenarioTest: the most recent move wins |
| MERGE-5 If both devices edited the same text box, both versions are kept side by side, marked … | ScenarioTest: the same text box edited on both devices keeps both versions until one is chosen<br>ScenarioTest: a text box deleted on one device but edited on the other stays<br>LectureToolsTest: a version of an AI note that arrives while it is being edited is not replaced<br>SyncUiTest: a manual sync shows what came and lets the user choose a version<br>WritingTest: a version that arrives while typing in the same text box is not replaced |
| MERGE-6 If one device made a page smaller while the other wrote outside the new edge, the new … | ScenarioTest: nothing changes the size of a whiteboard, and work from both devices is on it<br>ScenarioTest: a page made smaller keeps new writing outside its edge and grows |
| MERGE-7 If two folders were moved into each other, the later move is ignored. | MergeTest: two devices always end up identical<br>ScenarioTest: a folder that comes back inside a folder that is now inside it does not make a circle<br>ScenarioTest: both devices change the order of folders, and a folder that moves away loses its place<br>ScenarioTest: two folders moved into each other |
| MERGE-8 Before a sync adds anything to a note, a version history point is made. | SyncTest: the user's own test case |
| MERGE-9 After a manual "Sync note" that brought changes, a dialog says what was added and … | SyncTest: a manual sync says what came and which text needs a choice<br>SyncUiTest: a manual sync shows what came and lets the user choose a version<br>SyncUiTest: automatic syncs only show a small message |
| MERGE-10 The user's own test case: they write on the tablet and the laptop at the same time, … | SyncTest: the user's own test case<br>ScenarioTest: the user's own case, with both devices changing the same page |

## QS

| Requirement | Tests |
| --- | --- |
| QS-1 Direct sync between tablet and laptop over the same Wi-Fi or hotspot. No server and no … | QuickSyncTest: the laptop finds the tablet in the network, and only its own<br>By hand: Finding each other in a real Wi-Fi: HUMAN_TODO.md |
| QS-2 The switch is in the note toolbar and turns it on or off for the whole app. | QuickSyncUiTest: the switch in a note works for the whole app and problems are said quietly |
| QS-3 It works only inside a note that both devices already have. It carries strokes, … | QuickSyncTest: finished strokes, pictures and pages arrive in under a second<br>QuickSyncTest: what was written before connecting is compared, and other things wait for OneDrive |
| QS-4 Everything else goes through OneDrive only: new notes, folders, lectures, PDFs, … | QuickSyncTest: what was written before connecting is compared, and other things wait for OneDrive |
| QS-5 Finished strokes and edits are sent as they happen. They arrive in under one second. … | QuickSyncTest: finished strokes, pictures and pages arrive in under a second |
| QS-6 If a slide's PDF is missing on the other device, its page says "Slide 12, waiting for … | RequirementsTest: a slide whose PDF is not here yet says so and still shows the ink |
| QS-7 Devices are paired once: the laptop shows a QR code and the tablet scans it. All … | QuickSyncTest: pairing with the picture of the code, and removing a device<br>QuickSyncTest: nobody else can read, change or repeat anything<br>QuickSyncUiTest: the laptop shows a code that stays the same, and says when it is paired<br>QuickSyncUiTest: the tablet reads the code from a photo or takes a typed one |
| QS-8 If the devices cannot reach each other, the app says so quietly and OneDrive takes … | QuickSyncTest: lost connections and restarts lose nothing, and being unreachable is said quietly<br>QuickSyncUiTest: the switch in a note works for the whole app and problems are said quietly<br>By hand: University Wi-Fi: HUMAN_TODO.md |
| QS-9 Do not build an internet relay. | RequirementsTest: the app talks to Microsoft and the releases page only |

## ERR

| Requirement | Tests |
| --- | --- |
| ERR-1 Every unexpected error opens a big pop-up with the exact error. The prototype shows it … | ErrorCenterTest: an unexpected error opens the pop-up with everything in it<br>ErrorPopUpTest: the pop-up shows the exact error, copies it, saves it and closes<br>MenusTest: the test in Settings opens the real pop-up and it is listed afterwards |
| ERR-2 It contains, in this order: | ErrorCenterTest: an unexpected error opens the pop-up with everything in it |
| ERR-3 Buttons: Copy error (everything, as text), Save report (a text file), Try again where … | ErrorCenterTest: try again closes the pop-up and repeats the action<br>ErrorPopUpTest: the pop-up shows the exact error, copies it, saves it and closes<br>ErrorPopUpTest: try again is offered where it makes sense |
| ERR-4 If the app crashes completely, the error is written to disk first, and the pop-up … | ErrorCenterTest: a crash is on disk first and appears at the next start, once<br>ErrorCenterTest: the pop-up still opens when the report cannot be written<br>FileReportStoreTest: a crash stays unseen until the pop-up was closed<br>FileReportStoreTest: a damaged report never stops the start<br>FileReportStoreTest: errors on background threads reach the pop-up and the app keeps running |
| ERR-5 The same error repeated shows one pop-up with a counter, not many. A pop-up never … | ErrorCenterTest: the same error again only raises the counter<br>ErrorCenterTest: no pop-up while the pen is down<br>ErrorCenterTest: different errors are shown one after the other |
| ERR-6 Reports never contain note content, prompts, file contents, keys or sign-in data. File … | ErrorCenterTest: reports hide names, paths, keys and sign-in data |
| ERR-7 Settings has "Recent errors", with the last 100 reports, and "Test the error pop-up", … | ErrorCenterTest: only the last 100 reports are kept<br>FileReportStoreTest: keeps the newest 100 reports, newest first<br>MenusTest: the test in Settings opens the real pop-up and it is listed afterwards |
| ERR-8 Expected problems are handled without this pop-up: offline, OneDrive busy, sign-in … | ErrorCenterTest: an expected problem shows a plain message and no pop-up<br>InkTest: damaged ink gives a clear error and never hangs<br>SqlStoreTest: a full disk loses nothing that was saved<br>SqlStoreTest: a missing database starts empty instead of failing |

## SET

| Requirement | Tests |
| --- | --- |
| SET-1 OneDrive (connect, status, sign out), Keys and IDs, Paired devices, Pens and S Pen … | PdfScreenTest: a changed setting counts at once in an open note, also while the disk is busy<br>SyncUiTest: entering the client ID, connecting, and signing out |
| SET-2 Keys and IDs: a field for the Microsoft application (client) ID, with "Test … | GraphTest: the client ID is checked, kept encrypted, and only its end is shown<br>SecretsTest: secrets are encrypted on the disk and can be read back<br>SecretsTest: only the last four characters are shown again<br>SyncUiTest: entering the client ID, connecting, and signing out<br>By hand: The real sign-in: HUMAN_TODO.md |
| SET-3 Storage shows how much notes, slides and recordings use. | WelcomeTest: storage shows notes, slides, recordings and images |
| SET-4 Drawing detail: Sharpest, Balanced (default), Fastest. | RequirementsTest: drawing detail simplifies only while something moves |
| SET-5 If notes have not synced for 3 days, a message says so and warns that uninstalling the … | SyncUiTest: after three days without a sync there is a warning |

## HELP

| Requirement | Tests |
| --- | --- |
| HELP-1 One searchable help page, and a short tip the first time a feature is used. Tips can … | MenusTest: the help page can be searched<br>WelcomeTest: a tip comes the first time, does not cover the page, and does not come back |
| HELP-2 First start: connect OneDrive (paste the ID, sign in) or skip it and use the app offline. | WelcomeTest: the first start offers OneDrive or working offline, once |

## INST

| Requirement | Tests |
| --- | --- |
| INST-1 Windows: one folder with everything in it, no installer. It contains the app and a … | FoldersTest: only one instance runs, and the second one wakes the first<br>FoldersTest: the library for formulas stays in the app's folder<br>SqlStoreTest: a copied folder becomes a device of its own, and moving it loses nothing |
| INST-2 If the folder is inside a OneDrive folder, warn and suggest moving it, because syncing … | FoldersTest: a folder that OneDrive syncs is recognized<br>UpdateUiTest: a folder inside OneDrive is pointed out |
| INST-3 Android: a signed APK. All data is in the app's private storage. | RequirementsTest: private storage, own development builds, and releases only from a tag<br>By hand: Installing on the tablet: HUMAN_TODO.md |
| INST-4 Both are built by GitHub Actions and published on the Releases page of the public code … | RequirementsTest: private storage, own development builds, and releases only from a tag<br>By hand: The first release on GitHub: HUMAN_TODO.md |
| INST-5 The app checks for new versions at start and once a day, downloads them in the … | UpdateTest: a new version is downloaded, verified and offered<br>UpdateTest: a check on a dead connection ends soon, and the next one works<br>UpdateUiTest: an update is offered and installed only when the user says so<br>UpdateUiTest: the tablet reminds of Samsung's Auto Blocker before an update and the laptop does not |
| INST-6 An update never touches data. Notes are backed up first. If the new version does not … | SqlStoreTest: when a newer version changed the database but did not start, the backup from before comes back<br>SqlStoreTest: what an older version kept without understanding it counts after the update<br>UpdateTest: a version is unpacked next to the old one and switched in one step<br>UpdateTest: killing the app during an update always leaves a complete version<br>UpdateTest: when the new version does not start, the old one comes back<br>UpdateUiTest: an update is offered and installed only when the user says so<br>By hand: `scripts/try_update.py` and `scripts/try_update_tablet.py` |
| INST-7 Downloads are verified before installing. | UpdateTest: a new version is downloaded, verified and offered<br>UpdateTest: nothing with a wrong signature or a wrong content is installed<br>UpdateTest: the key in the app is a valid one |
| INST-8 Development builds use a different application ID, name and data folder, so they never … | RequirementsTest: private storage, own development builds, and releases only from a tag |
| INST-9 After an update, the app says once that it worked and which version is running now. | UpdateUiTest: after an update the app says once that it worked |

## PERF

| Requirement | Tests |
| --- | --- |
| PERF-1 The pen is measured on a page with 5,000 strokes while a sync and a PDF export run. | By hand: Measured with `scripts/measure_tablet.py`, see docs/performance.md. The real tablet: HUMAN_TODO.md |
| PERF-2 Only the current page, the one above and the one below are kept in RAM at full … | RequirementsTest: only pages near the view are kept, and a page that is not ready shows its preview |
| PERF-3 Pages are drawn in tiles. Large pages keep only the visible tiles and a ring around … | EditLogicTest: the table of squares finds the same as looking at everything |
| PERF-4 Every page has a small preview stored on the device. A page or tile that is not ready … | ProgressUiTest: the small picture of a page has its images in it, also when one arrives later<br>RequirementsTest: only pages near the view are kept, and a page that is not ready shows its preview<br>SpeedUiTest: a note with 100 pages opens at once, and a page gets sharp quickly |
| PERF-5 Level of detail: when zoomed out or scrolling fast, strokes and images are simplified … | BoardTest: the board looks the same far from the middle, and the grid gets wider from far away<br>RequirementsTest: drawing detail simplifies only while something moves |
| PERF-6 Leaving a note saves it, then removes it from RAM. If saving fails, it stays in RAM … | SpeedUiTest: a note with 100 pages opens at once, and a page gets sharp quickly<br>WritingTest: when saving fails the note stays in memory, the error opens, and trying again saves it |
