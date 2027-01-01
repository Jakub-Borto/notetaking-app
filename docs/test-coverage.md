# Which tests cover which requirement

Made by `python scripts/gen-coverage.py`. Do not edit by hand.


## UI

| Requirement | Tests |
| --- | --- |
| UI-1 Always dark, with white pages. No light mode and no setting for it. | RequirementsTest: the colors of the SPEC, always dark, with enough contrast |
| UI-2 Colors: | RequirementsTest: the colors of the SPEC, always dark, with enough contrast |
| UI-3 Font: Figtree, bundled. Icons: Lucide, bundled. Include both licenses in the app and … | RequirementsTest: font, icons and libraries come with their licenses |
| UI-4 Text has a contrast of at least 4.5:1. Touch targets are at least 44 dp. | RequirementsTest: the colors of the SPEC, always dark, with enough contrast<br>RequirementsTest: everything that can be pressed is large enough for a finger and has a name<br>StudyPageTest: Study on the upright tablet and in a small window<br>StudySessionTest: a quiz on the tablet, upright and in a small window |
| UI-5 Works in landscape and portrait, and in a resized Windows window. When the toolbar … | MenusTest: nothing is cut off in portrait and in small windows<br>StudyImportTest: the lecture page fits on the tablet, upright and across, and in a small window<br>StudyPageTest: both switches fit on the tablet, upright and across, and in a small window<br>StudyPageTest: Study on the upright tablet and in a small window<br>StudySessionTest: a quiz on the tablet, upright and in a small window<br>WritingTest: a finger drags the frame on the tablet, also when the page is small, and the page stays |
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
| ORG-3 Any folder or lecture can have its own prompts, written by the user: for notes, for … | LectureToolsTest: each of the three prompts has a text and an MD file, which comes along in the zip<br>MenusTest: renaming, coloring, prompts and moving |
| ORG-4 A lecture or folder without a prompt uses the closest one above it, for each of the … | NavigationTest: the closest prompt above applies, and prompts are never combined<br>StudyStoreTest: text and MD file are one prompt, each of the three on its own, and both stay after a restart |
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
| PDF-7 "Export PDF" in every note: file name, whole note, this page or chosen pages, with or … | BoardTest: pictures, PDFs and files show what is on the board<br>LectureToolsTest: endless pages are only split when the user wants it<br>SlidesTest: the export dialog with all its choices |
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
| INK-10 Quick shapes: draw a line, triangle, rectangle, square, circle or ellipse, then hold … | EditLogicTest: a line that is drawn gets a straight angle, however long it is, and stays next to the pen<br>EditLogicTest: the end of a held line follows the pen, and its start stays<br>EditLogicTest: held shapes grow at the corner next to the pen, and the opposite corner stays<br>EditLogicTest: a tilted shape stays tilted and keeps its right angles while it is held<br>EditLogicTest: hand-drawn shapes become clean ones, in every size and direction<br>EditLogicTest: handwriting does not become a shape<br>WritingTest: holding still turns a stroke into a clean shape, and one undo brings back the stroke<br>WritingTest: with snapping, a held line becomes level, upright or diagonal, and lets go again<br>WritingTest: without snapping, a held line follows the pen exactly<br>WritingTest: a held circle grows with the pen, and only resting changes nothing |
| INK-11 Laser pointer: a tool that draws a bright red line for explaining something. It stays … | WritingTest: the laser pointer fades by itself, lights up again and leaves nothing behind |

## OBJ

| Requirement | Tests |
| --- | --- |
| OBJ-1 Nothing on a page moves unless it was selected with the lasso first. The only … | WritingTest: selecting, moving, resizing, turning and deleting |
| OBJ-2 The lasso selects any mix of ink, shapes, images and text boxes. A selection can be … | BoardTest: the lasso, text and copying from a page to a board<br>WritingTest: selecting, moving, resizing, turning and deleting<br>WritingTest: one piece of an erased line can be moved alone<br>WritingTest: copy, cut and paste, also into another note, with a picture for other apps<br>WritingTest: several things and pieces of erased lines are duplicated as they look, and again and again |
| OBJ-3 Copying a selection also puts a picture of it on the system clipboard, for other apps. | WritingTest: copy, cut and paste, also into another note, with a picture for other apps |
| OBJ-4 The shapes panel has: basic shapes and many kinds of triangles; polygons, stars and … | EditLogicTest: every shape can be placed in every direction<br>WritingTest: placing shapes goes exactly where the pen goes, and reshaping a corner snaps |
| OBJ-5 "My shapes": a lasso selection can be saved as a reusable shape. These sync between … | WritingTest: a selection becomes one of My shapes and can be placed |
| OBJ-6 Shape sets are data, so new sets can be added without changing other code. | EditLogicTest: every shape can be placed in every direction |
| OBJ-7 Snapping, on by default, has one toolbar button: | EditLogicTest: lines snap to every 45 degrees but other angles stay possible<br>EditLogicTest: a line that is drawn gets a straight angle, however long it is, and stays next to the pen<br>EditLogicTest: what is scrolled away only counts where nothing in view is close, each direction on its own<br>EditLogicTest: boxes snap to edges and centers of what is near and show a guide<br>EditLogicTest: things on the page before and after pull only to the left, middle and right<br>EditLogicTest: the end of a line can meet another thing and be level at the same time<br>WritingTest: placing shapes goes exactly where the pen goes, and reshaping a corner snaps<br>WritingTest: with snapping, lines and arrows from the panel become level, upright or diagonal<br>WritingTest: with snapping, a held line becomes level, upright or diagonal, and lets go again<br>WritingTest: without snapping, a held line follows the pen exactly<br>WritingTest: what is on the screen wins over what is scrolled away<br>WritingTest: things line up with what is scrolled away and with the page before<br>WritingTest: it snaps to other things, with a guide |
| OBJ-8 Shapes and lines are never linked to each other. | RequirementsTest: moving a shape leaves what touches it where it is |
| OBJ-9 On the tablet, holding a finger still on the page shows a "Paste" button right there. … | WritingTest: holding a finger offers to paste a selection, a text or a picture right there |
| OBJ-10 "Duplicate" is in the bar of a selection, and Ctrl+D on the laptop. It puts a copy one … | EditLogicTest: a duplicate lies next to the original, on the page and never exactly on something the same<br>WritingTest: a selection is duplicated next to itself, can be moved at once, and leaves the clipboard alone<br>WritingTest: several things and pieces of erased lines are duplicated as they look, and again and again |

## TXT

| Requirement | Tests |
| --- | --- |
| TXT-1 Typed text lives in boxes that can be placed anywhere. There is no flowing document … | EditLogicTest: formatting stays with its letters while typing<br>BoardTest: the lasso, text and copying from a page to a board<br>WritingTest: only the text is visible, and what is behind it shows through<br>WritingTest: lists with Tab and Enter, buttons for the tablet, neat lines and the same in a PDF<br>WritingTest: typing, formatting, saving by itself and editing again |
| TXT-2 Pressing a text box with the text tool edits it. While it is open, it can be moved and … | WritingTest: typing, formatting, saving by itself and editing again |
| TXT-3 Autosave while typing: at the latest half a second after the last key, and always when … | WritingTest: typing, formatting, saving by itself and editing again<br>WritingTest: typing without any pause is saved while typing |
| TXT-4 Lists and indentation as in Word: bullet points, numbers, letters and arrows. Enter … | EditLogicTest: Enter makes the next item, and an empty item ends the list<br>EditLogicTest: Tab goes one level deeper with another marker, Shift+Tab goes back<br>EditLogicTest: Backspace takes the marker away, and numbers always count through<br>EditLogicTest: a selection becomes a list, changes its kind and becomes text again, and keeps its formatting<br>EditLogicTest: no way of typing breaks a list or loses letters<br>PdfTest: an empty bullet is only an outline, and what follows is filled again<br>WritingTest: lists with Tab and Enter, buttons for the tablet, neat lines and the same in a PDF |
| TXT-5 An open text box has a frame. Its dots change the size: the sides make it wider or … | TextFrameTest: the sides change the width and the lines break anew<br>TextFrameTest: taller and shorter, but never shorter than the text<br>TextFrameTest: the corners change both, and nothing leaves the page<br>TextFrameTest: what a press grabs, and the text keeps the inside<br>TextFrameTest: a part of the box always stays on the page<br>TextFrameTest: rounding is no chosen height<br>WritingTest: an open text box gets wider, narrower, taller and shorter with its frame<br>WritingTest: it moves with its frame and with the handle below, and each is one step for undo<br>WritingTest: dragging inside selects text, a press outside closes it, and an empty box can be moved before typing<br>WritingTest: it snaps to other things, with a guide<br>WritingTest: a box that was turned or made larger with the lasso keeps that<br>WritingTest: a finger drags the frame on the tablet, also when the page is small, and the page stays |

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
| AI-2 It copies the prompt to the clipboard and prepares the files: notes, slides and AI … | AiPlanTest: AI notes are PDFs, split like others and combined under their own name<br>AiPlanTest: two things with the same name do not overwrite each other<br>BoardTest: pictures, PDFs and files show what is on the board<br>LectureToolsTest: files for AI with a prompt, without one, and what is missing<br>LectureToolsTest: the tablet still shares the files themselves, or one zip<br>LectureToolsTest: endless pages are only split when the user wants it |
| AI-3 The laptop puts one zip into the user's Downloads folder, never replaces one that is … | FoldersTest: a zip in Downloads never replaces one that is there<br>LectureToolsTest: files for AI with a prompt, without one, and what is missing<br>LectureToolsTest: the tablet still shares the files themselves, or one zip |
| AI-4 PDFs over 100 pages are split, because Claude looks at pictures only in PDFs of up to … | AiPlanTest: long PDFs are split at 100 pages without losing one<br>AiPlanTest: with more than 20 files notes are combined first<br>AiPlanTest: AI notes are PDFs, split like others and combined under their own name<br>PdfTest: joining and splitting keeps every page |
| AI-5 Without any prompt, the user can write one and choose where to save it, or continue … | LectureToolsTest: files for AI with a prompt, without one, and what is missing |
| AI-6 AI notes are PDFs that the user adds to a lecture with "Add PDF". They are kept apart … | LectureToolsTest: Markdown, tables, code and formulas are understood<br>LectureToolsTest: a version of an AI note that arrives while it is being edited is not replaced<br>LectureToolsTest: an AI note from before they were PDFs can still be read, edited, renamed and deleted<br>PdfScreenTest: AI notes are a PDF that opens in a tab, and the file stays as it is<br>PdfScreenTest: a damaged PDF gives a message and adds nothing |
| AI-7 The app needs no API key and never contacts an AI service, with one exception: Claude … | RequirementsTest: the app talks to Microsoft and the releases page only, and to Anthropic from one place |
| AI-8 Each of the three prompts can have one MD or TXT file of up to 500 KB, in UTF-8. It is … | AiPlanTest: the MD file of the prompt keeps its name, and the copied text says it<br>SqlStoreTest: an MD file that version 3_1_1 received without understanding it is there after the update<br>StudyStoreTest: text and MD file are one prompt, each of the three on its own, and both stay after a restart<br>LectureToolsTest: each of the three prompts has a text and an MD file, which comes along in the zip<br>LectureToolsTest: on the tablet the MD file is shared with the others, and a note with the same name moves aside<br>PhoneTest: the window for prompts with its MD files fits an upright phone |

## DROP

| Requirement | Tests |
| --- | --- |
| DROP-1 On the laptop, files can be dragged from the Explorer or the desktop into an open … | DropIntoTest: only the boxes where the dragged files belong light up |
| DROP-2 The box where they are let go is where they go, also several at once. Files of another … | DropIntoTest: the box where they are let go decides, also for several at once<br>DropIntoTest: several zips are checked one after the other |
| DROP-3 Next to the boxes nothing is guessed: a message says where the files belong. Only … | DropIntoTest: next to the boxes nothing is guessed, except for questions |

## SAVE

| Requirement | Tests |
| --- | --- |
| SAVE-1 Autosave is always on. Every finished stroke and edit is saved on the device at once. | KillTest: killing the app at any moment loses nothing that was shown as saved<br>SampleData: saving a stroke takes the same short time in a note with 500 pages<br>SqlStoreTest: a change that never reached the disk leaves no gap that others would wait for<br>SqlStoreTest: what was written is there after opening again<br>SqlStoreTest: writing waits until the disk has everything<br>SqlStoreTest: a failed write changes nothing and can be repeated<br>SqlStoreTest: a change whose number is taken is reported and never silently dropped<br>WelcomeTest: parts of the screen never read from notes that are being closed<br>WritingTest: writing with every pen, undo and redo<br>WritingTest: typing without any pause is saved while typing |
| SAVE-2 The Save button (Ctrl+S) saves immediately, confirms it, and marks a point in version … | WritingTest: saving marks a point, and going back restores exactly that and can be undone |
| SAVE-3 A small status line always says where the work is, without covering the page: | StatusTest: the status line says exactly what the SPEC lists<br>SyncUiTest: a sync that did not work says why, with details to copy<br>WelcomeTest: pressing the status shows what waits and when the devices synced |
| SAVE-4 Version history per note: Save presses, before every sync that brought changes, and … | SqlStoreTest: the operations of a note at an earlier time can be read back<br>RestoringTest: going back to any point restores exactly that state, and undo exactly the newer one<br>WritingTest: saving marks a point, and going back restores exactly that and can be undone<br>WritingTest: the version from before writing has nothing newer in it, also when it is kept late |
| SAVE-5 One local backup a day, of which the newest is kept, and one before every update and … | OldFormatsTest: every older database opens and shows exactly the same<br>SqlStoreTest: only the newest daily backup is kept, and it is complete<br>SqlStoreTest: a damaged database is kept, restored from the backup and completed from what can be read<br>SqlStoreTest: damage that is found while the app runs is repaired at the next start<br>SqlStoreTest: a file that is not a database at all does not stop the start |
| SAVE-6 "Export everything" in Settings: the folder structure with PDFs, text files, original … | BoardTest: pictures, PDFs and files show what is on the board<br>WelcomeTest: export everything keeps the folders and every kind of content |

## BIN

| Requirement | Tests |
| --- | --- |
| BIN-1 Deleting a page, note, lecture or folder moves it to the bin on all devices. | NavigationTest: when the open place is deleted the app goes to the closest folder that is left<br>ScenarioTest: a note deleted on one device and edited on the other is in the bin on both, with the new work<br>MenusTest: deleting and restoring a lecture with its notes |
| BIN-2 Restoring puts it back in its original place on both devices. A page returns to its … | NavigationTest: something whose folder is gone for good appears at the top level<br>MenusTest: deleting and restoring a lecture with its notes |
| BIN-3 After 30 days it is permanently deleted from both devices and from the app's OneDrive … | FilesTrackTest: without a device that is away they go soon, and with one after 30 days at the latest<br>SyncTest: what was deleted for good also disappears from OneDrive<br>SqlStoreTest: a stroke that arrived before its page is gone too when the note is deleted for good<br>SqlStoreTest: a wrong clock does not empty the bin<br>StudyStoreTest: after 30 days a question is gone, and restoring before brings back its progress<br>ScenarioTest: a stroke that arrived before its page is gone too when the note is deleted for good<br>ScenarioTest: a purged note is gone on both devices |
| BIN-4 If another device had new work in the item that the deleting one did not know, that … | DeletionWatchTest: only the device with new work asks, and says exactly what is new and who deleted it<br>ScenarioTest: a note deleted on one device and edited on the other is in the bin on both, with the new work |
| BIN-5 If a device was offline for more than 30 days and has new work in an item that was … | DeletionWatchTest: after 40 days without the phone it comes back into the bin and asks<br>StudyStoreTest: a new answer does not bring back a deleted lecture, but new questions do<br>ScenarioTest: new work in something that was permanently deleted brings it back into the bin |
| BIN-6 Single strokes, images and text boxes do not go to the bin. Undo and version history … | RequirementsTest: a deleted stroke does not go to the bin, and undo brings it back |
| BIN-7 "Delete permanently" at every item and "Empty bin" delete without waiting for the 30 … | SqlStoreTest: deleting for good without waiting removes only that, and only when it is certain<br>PdfScreenTest: one thing is deleted permanently, after a question, and the rest stays<br>PdfScreenTest: emptying the bin takes exactly what the question was about<br>PdfScreenTest: undo never shows a page again that was deleted permanently |

## SYNC

| Requirement | Tests |
| --- | --- |
| SYNC-1 OneDrive is always the main sync and backup, in the app's own folder. The app only … | GraphTest: listing, reading, writing and deleting, with several pages of names<br>OldOpFilesTest: operation files of every earlier version can be read<br>SyncTest: a new device gets everything, also when old changes are only left in a snapshot<br>SqlStoreTest: a snapshot in portions gives an empty database everything<br>By hand: The real OneDrive: HUMAN_TODO.md |
| SYNC-2 On start, all notes sync. The user can work at once, and a note that is opened goes … | GraphTest: changes go up by themselves after a pause, and an interrupted sync tries again<br>ProgressTest: the pictures of the note on the screen come first, also when it is opened while others are on their way |
| SYNC-3 Entering a folder, lecture or note checks OneDrive for changes to it. The local … | SyncUiTest: every place has the same button, which always syncs everything, and entering a place looks for changes |
| SYNC-4 Every screen with notes has one sync button. It always works both ways: it is called … | SyncTest: a sync from inside a note sends and gets everything, and says what came into that note<br>SyncUiTest: every place has the same button, which always syncs everything, and entering a place looks for changes |
| SYNC-5 Automatic uploads: about 30 seconds after the last change, and at least every 2 … | GraphTest: changes go up by themselves after a pause, and an interrupted sync tries again |
| SYNC-6 Without internet, changes wait on the device and upload later. Nothing is ever lost … | ChaosTest: old copies, twins, an emptied or damaged OneDrive and lost devices lose nothing<br>GraphTest: a file that exists is never replaced by accident<br>GraphTest: limits, full storage, no connection and an expired sign-in are told apart<br>SyncKillTest: killing both apps during imports and syncs loses nothing<br>SyncTest: a quiet sync sends nothing, and one stroke does not send the note again<br>SyncTest: a device that has not received the changes yet keeps their files alive, a removed one does not<br>SyncTest: random work with a network that fails at any moment |
| SYNC-7 Only changes are sent, never a whole note because of one stroke. Files are sent once. … | GraphTest: a large upload continues where it stopped, also after the app was closed<br>GraphTest: an answer that got lost and a forgotten upload are handled<br>GraphTest: a download continues where it stopped<br>SyncKillTest: killing both apps during imports and syncs loses nothing<br>SyncTest: a quiet sync sends nothing, and one stroke does not send the note again |
| SYNC-8 A connection on which nothing moves for 25 seconds is given up, and the next try uses … | GraphTest: a connection that went silent is given up soon, and the next try works<br>GraphTest: a new folder reaches the other device although the connection went silent in between<br>GraphTest: a slow connection that still moves is not given up<br>UpdateTest: a check on a dead connection ends soon, and the next one works |
| SYNC-9 A pressed sync button says at once that it works and what it is doing (checking, … | GraphTest: pressing the button cuts off a sync that is stuck, and works at once when OneDrive answers again<br>SyncTest: damaged or deleted changes are never called up to date, and come back with the next sync of their device<br>SyncUiTest: a pressed sync button says at once what happens, and at the end how it went<br>SyncUiTest: a sync that did not work says why, with details to copy |
| SYNC-10 The folder of the app can be copied, moved, or replaced by an older copy, and nothing … | ChaosTest: an old copy is noticed, also when its changes are gone from OneDrive<br>ChaosTest: an old copy is noticed, also when OneDrive was emptied<br>ChaosTest: an old copy that was never synced is noticed in another folder<br>ChaosTest: an old copy is noticed, also when its changes are damaged and its report is gone<br>ChaosTest: old copies, twins, an emptied or damaged OneDrive and lost devices lose nothing<br>SqlStoreTest: a copied folder becomes a device of its own, and moving it loses nothing<br>SqlStoreTest: a new identity in the middle of the work changes nothing that can be seen<br>SqlStoreTest: changes with this device's name that it does not know show that these notes are an old copy |
| SYNC-11 What was deleted or damaged in the OneDrive folder from outside is sent again by any … | ChaosTest: an old copy is noticed, also when its changes are gone from OneDrive<br>ChaosTest: an old copy is noticed, also when OneDrive was emptied<br>ChaosTest: an old copy that was never synced is noticed in another folder<br>ChaosTest: an old copy is noticed, also when its changes are damaged and its report is gone<br>ChaosTest: old copies, twins, an emptied or damaged OneDrive and lost devices lose nothing<br>SyncTest: damaged or deleted changes are never called up to date, and come back with the next sync of their device |
| SYNC-12 Sending and getting show how far they are, in the status line, in the message of a … | GraphTest: an upload tells how far it is, also within a part and for smaller files<br>ProgressTest: sending many changes counts up, and a single stroke stays a short word<br>ProgressTest: pictures and recordings show how many and how many megabytes, in both directions<br>ProgressTest: tidying up in OneDrive is not silent either<br>ProgressUiTest: the status line, the message and the details show how far sending is<br>ProgressUiTest: closing in the middle of a large upload asks first, a small one does not |

## SYNC3

| Requirement | Tests |
| --- | --- |
| SYNC3-2 A device that is off for days or weeks does not slow down the others, and does not … | SyncTest: while a device is away, the others do not send a full copy with every sync<br>SyncTest: a device that is away for more than 14 days does not hold up tidying, and loses nothing<br>SyncTest: many small files are not kept for a device that is away, however much the others write |
| SYNC3-6 Notes, questions and answers sync first and never wait for files. What the user looks … | FilesTrackTest: answers and strokes do not wait for a large file, in both directions<br>FilesTrackTest: the small ones come first and recordings last, and something new gets its turn between two files<br>FilesTrackTest: when the connection is lost during a file, the changes are safe and the file comes later<br>FilesTrackTest: what is new in a note is said at once, not after the files<br>FilesTrackTest: the first day without Wi-Fi asks before it gets all notes at once |
| SYNC3-9 Something was deleted on one device, while another one had new work in it that the … | OlderVersionsTest: an older version understands a deletion that says what the device knew, and the other way round<br>DeletionWatchTest: only the device with new work asks, and says exactly what is new and who deleted it<br>DeletionWatchTest: without new work nobody is asked, also when it was changed here before<br>DeletionWatchTest: work that was sent already, but that the deleting device had not got, counts too<br>DeletionWatchTest: a folder is one question with everything in it, and a page is one too<br>DeletionWatchTest: after 40 days without the phone it comes back into the bin and asks<br>DeletionWatchTest: an answer is no new work, but new questions are<br>DeletionWatchTest: when it was restored on another device meanwhile, the question goes away<br>DeletionWatchTest: a deletion from an older version of the app asks about what is newer than it<br>SyncUiTest: a window asks about something that was deleted elsewhere while there was new work in it<br>SyncUiTest: several things are one list, and closing it keeps them deleted<br>SyncUiTest: the window waits while something else is open |
| SYNC3-10 Files of things that were deleted for good stay in OneDrive until every device knows … | FilesTrackTest: a file that was deleted for good stays in OneDrive until every device knows, and comes back with what was restored<br>FilesTrackTest: without a device that is away they go soon, and with one after 30 days at the latest |

## MERGE

| Requirement | Tests |
| --- | --- |
| MERGE-1 The app compares individual changes, not whole notes. A newer note never replaces an … | SyncTest: random work with a network that fails at any moment<br>SqlStoreTest: the database and the simulator always agree<br>StudyStoreTest: the database and the simulator agree about Study too<br>MergeTest: two devices always end up identical<br>MergeTest: three devices always end up identical<br>MergeTest: wrong clocks change nothing about it<br>ScenarioTest: the same changes arriving twice, by quick sync and OneDrive, appear once<br>ScenarioTest: wrong clocks lose nothing |
| MERGE-2 New ink, images, text boxes, pages and notes from both devices are all kept. | MergeTest: two devices always end up identical |
| MERGE-3 Anything erased or deleted on one device also disappears on the other. Syncing never … | InkTest: parts erased on both devices are all gone, in any order<br>ScenarioTest: erased on one device and moved on the other stays erased<br>ScenarioTest: what one device erased never comes back through the other |
| MERGE-4 If both devices moved or resized the same object, the most recent change wins. | ScenarioTest: the most recent move wins |
| MERGE-5 If several devices edited the same text box, all versions are kept side by side, … | ScenarioTest: the same text box edited on both devices keeps both versions until one is chosen<br>ScenarioTest: a text box deleted on one device but edited on the other stays<br>LectureToolsTest: a version of an AI note that arrives while it is being edited is not replaced<br>SyncUiTest: a manual sync shows what came and lets the user choose a version<br>WritingTest: a version that arrives while typing in the same text box is not replaced |
| MERGE-6 If one device made a page smaller while the other wrote outside the new edge, the new … | ScenarioTest: nothing changes the size of a whiteboard, and work from both devices is on it<br>ScenarioTest: a page made smaller keeps new writing outside its edge and grows |
| MERGE-7 If two folders were moved into each other, the later move is ignored. | MergeTest: two devices always end up identical<br>ScenarioTest: a folder that comes back inside a folder that is now inside it does not make a circle<br>ScenarioTest: both devices change the order of folders, and a folder that moves away loses its place<br>ScenarioTest: two folders moved into each other |
| MERGE-8 Before a sync adds anything to a note, a version history point is made. | SyncTest: the user's own test case |
| MERGE-9 After a sync button was pressed inside a note and brought changes to it, a dialog says … | FilesTrackTest: what is new in a note is said at once, not after the files<br>SyncTest: a manual sync says what came and which text needs a choice<br>SyncUiTest: a manual sync shows what came and lets the user choose a version<br>SyncUiTest: automatic syncs only show a small message |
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
| QS-7 Devices are paired once: the laptop shows a QR code and the tablet scans it. All … | QuickSyncTest: every code can be read from its picture, also turned, small or large<br>QuickSyncTest: pairing with the picture of the code, and removing a device<br>QuickSyncTest: nobody else can read, change or repeat anything<br>QuickSyncUiTest: the laptop shows a code that stays the same, and says when it is paired<br>QuickSyncUiTest: the tablet reads the code from a photo or takes a typed one |
| QS-8 If the devices cannot reach each other, the app says so quietly and OneDrive takes … | QuickSyncTest: stopping while the tablet answers a search is no error<br>QuickSyncTest: an answer that the network does not take is no error, and the next one arrives<br>QuickSyncTest: lost connections and restarts lose nothing, and being unreachable is said quietly<br>QuickSyncUiTest: the switch in a note works for the whole app and problems are said quietly<br>By hand: University Wi-Fi: HUMAN_TODO.md |
| QS-9 Do not build an internet relay. | RequirementsTest: the app talks to Microsoft and the releases page only, and to Anthropic from one place |

## ERR

| Requirement | Tests |
| --- | --- |
| ERR-1 Every unexpected error opens a big pop-up with the exact error. The prototype shows it … | ErrorCenterTest: an unexpected error opens the pop-up with everything in it<br>ErrorPopUpTest: the pop-up shows the exact error, copies it, saves it and closes<br>GradingUiTest: an unexpected error opens the pop-up, and the answer waits<br>MenusTest: the test in Settings opens the real pop-up and it is listed afterwards |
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
| SET-4 Drawing detail: Sharpest (default), Balanced, Fastest. Each device has its own. (The … | RequirementsTest: drawing detail simplifies only while something moves<br>RequirementsTest: a device with the old standard gets Sharpest once, keeps everything else, and its own choice from then on<br>RequirementsTest: after a flick the writing is sharp as soon as it is slow, not only when it stands |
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
| INST-5 The app checks for new versions at start and once a day, downloads them in the … | UpdateTest: a new version is downloaded, verified and offered<br>UpdateTest: a new version waits for Wi-Fi, or for the user<br>UpdateTest: a check on a dead connection ends soon, and the next one works<br>UpdateUiTest: an update is offered and installed only when the user says so<br>UpdateUiTest: the tablet reminds of Samsung's Auto Blocker before an update and the laptop does not |
| INST-6 An update never touches data. Notes are backed up first. If the new version does not … | SqlStoreTest: when a newer version changed the database but did not start, the backup from before comes back<br>SqlStoreTest: what an older version kept without understanding it counts after the update<br>SqlStoreTest: an MD file that version 3_1_1 received without understanding it is there after the update<br>UpdateTest: a version is unpacked next to the old one and switched in one step<br>UpdateTest: killing the app during an update always leaves a complete version<br>UpdateTest: when the new version does not start, the old one comes back<br>UpdateUiTest: an update is offered and installed only when the user says so<br>By hand: `scripts/try_update.py` and `scripts/try_update_tablet.py` |
| INST-7 Downloads are verified before installing. | UpdateTest: a new version is downloaded, verified and offered<br>UpdateTest: nothing with a wrong signature or a wrong content is installed<br>UpdateTest: the key in the app is a valid one |
| INST-8 Development builds use a different application ID, name and data folder, so they never … | RequirementsTest: private storage, own development builds, and releases only from a tag |
| INST-9 After an update, the app says once that it worked and which version is running now. | UpdateUiTest: after an update the app says once that it worked |

## PERF

| Requirement | Tests |
| --- | --- |
| PERF-1 The pen is measured on a page with 5,000 strokes while a sync and a PDF export run. | By hand: Measured with `scripts/measure_tablet.py`, see docs/performance.md. The real tablet: HUMAN_TODO.md |
| PERF-2 Only the current page, the one above and the one below are kept in RAM at full … | RequirementsTest: only pages near the view are kept, and a page that is not ready shows its preview<br>StudyPageTest: the numbers shown are always those of the last change<br>StudyRulesTest: writing in a note does not calculate Study again, and a new day does |
| PERF-3 Pages are drawn in tiles. Large pages keep only the visible tiles and a ring around … | EditLogicTest: the table of squares finds the same as looking at everything |
| PERF-4 Every page has a small preview stored on the device. A page or tile that is not ready … | ProgressUiTest: the small picture of a page has its images in it, also when one arrives later<br>RequirementsTest: only pages near the view are kept, and a page that is not ready shows its preview<br>SpeedUiTest: a note with 100 pages opens at once, and a page gets sharp quickly |
| PERF-5 Level of detail: when zoomed out or scrolling fast, strokes and images are simplified … | BoardTest: the board looks the same far from the middle, and the grid gets wider from far away<br>RequirementsTest: drawing detail simplifies only while something moves<br>RequirementsTest: after a flick the writing is sharp as soon as it is slow, not only when it stands |
| PERF-6 Leaving a note saves it, then removes it from RAM. If saving fails, it stays in RAM … | SpeedUiTest: a note with 100 pages opens at once, and a page gets sharp quickly<br>WritingTest: when saving fails the note stays in memory, the error opens, and trying again saves it |

# Study (docs/STUDY.md)

## PLACE

| Requirement | Tests |
| --- | --- |
| PLACE-1 There are two ways in. From the lecture: all its questions and cards, at any time. … | StudyPageTest: the card on Home, the Study page and its numbers |
| PLACE-2 Study uses the normal frame with sidebar and top bar. The path is Study > Calculus, … | StudyPageTest: the card on Home, the Study page and its numbers<br>StudyPageTest: an empty Study explains how to start, and Back goes one level up |
| PLACE-3 A quiz or a deck fills the whole window, without the sidebar. An X at the top left … | StudySessionTest: a whole quiz with every type of question |
| PLACE-4 Study is reached from its card on Home, which is always there. It gets no entry in the … | StudyPageTest: the card on Home, the Study page and its numbers |
| PLACE-5 A subject shows a small book icon everywhere its folder appears: at the end of its row … | StudyPageTest: a folder becomes a subject and shows it everywhere |

## MAKE

| Requirement | Tests |
| --- | --- |
| MAKE-1 A lecture has a Study bar below the prompt bar. Its content depends on the lecture: | StudyImportTest: questions are checked, added and taken back<br>StudyPageTest: a lecture is added to Study, and its bar says where it is<br>StudyPageTest: a learned lecture leaves the queue, and Keep it puts it back |

## PROMPT

| Requirement | Tests |
| --- | --- |
| PROMPT-1 There are three prompts. (Decided 2026-12-30.) | StudyStoreTest: each prompt is inherited on its own<br>StudyImportTest: three prompts in one window, each inherited on its own |

## MAKE

| Requirement | Tests |
| --- | --- |
| MAKE-2 "Get files for AI" first asks which prompt the user wants, shows it, and then selects … | StudyImportTest: files for a quiz, and for more questions later |
| MAKE-3 PDFs are always sent complete with their pictures, never as text only. | StudyImportTest: files for a quiz, and for more questions later |
| MAKE-4 What the app copies has two parts: the quiz prompt, which the user can edit, and the … | StudyImportTest: files for a quiz, and for more questions later |
| MAKE-5 The first quiz prompt, used until the user writes one: | StudyRulesTest: the first quiz prompt is there until the user writes one |
| MAKE-6 The fixed part. Fill in the braces. Keep this text in one place in the code and test … | QuizPromptTest: the examples in the prompt are read by the same code as a real file<br>QuizPromptTest: every example in the guide for other chats can be imported<br>StudyImportTest: files for a quiz, and for more questions later |
| MAKE-7 "More questions" works at any time. It also sends the existing questions as … | LearningRulesTest: what is due in a lecture, weak topics, and starting again<br>QuizPromptTest: more questions name what is there and what is often wrong<br>QuestionFileTest: the second file works, and has the picture it names<br>StudyImportTest: files for a quiz, and for more questions later |
| MAKE-8 After the files are ready, the list of next steps says: paste the prompt into Claude, … | StudyImportTest: files for a quiz, and for more questions later |

## FILE

| Requirement | Tests |
| --- | --- |
| FILE-1 The app accepts a zip with questions.json and img/, and also a single .json file … | QuestionFileTest: a folder around everything and a file without pictures are fine |
| FILE-2 The whole format. testdata/study/good.zip has one valid example of every type. | QuizPromptTest: every example in the guide for other chats can be imported<br>QuestionFileTest: the good file has one item of every type |
| FILE-3 Texts may contain Markdown as in the app today: bold, italic, code, code blocks, line … | StudyRulesTest: HTML is plain text, and a broken formula is shown as it is written |
| FILE-4 All of this works in every text the user reads: question, options, steps, pairs, … | StudyRulesTest: HTML is plain text, and a broken formula is shown as it is written |

## PIC

| Requirement | Tests |
| --- | --- |
| PIC-1 A picture stands in the text exactly where it should appear, written as in Markdown: | StudyImportTest: all questions can be read, with pictures and formulas, and deleted |
| PIC-2 Pictures can be anything that helps: a drawing, a diagram, a graph, a table or a part … | By hand: The import accepts PNG and JPG only: QuestionFileTest, broken.zip |
| PIC-3 The words in the square brackets describe the picture. The app shows them if the … | StudyRulesTest: a picture that is not there yet is described, and the quiz works |
| PIC-4 Pictures are shown on a white card with rounded corners, because they usually have … | StudyImportTest: all questions can be read, with pictures and formulas, and deleted |
| PIC-5 A picture must not give away the answer. If the picture shows the solution, it belongs … | By hand: A rule for Claude, in the prompt (QuizPrompt) |
| PIC-6 A picture that is named but missing in the zip is an import problem (IMP-4). A picture … | QuestionFileTest: the broken file gives exactly the three problems |
| PIC-7 File names never decide where a picture is stored. Two lectures, or two imports into … | StudyStoreTest: an import adds questions with their pictures and changes nothing else<br>StudyExportTest: two pictures with the same name keep apart in the export |
| PIC-8 The same picture used several times is stored once. | StudyStoreTest: an import adds questions with their pictures and changes nothing else |
| PIC-9 Pictures follow their question. When a question goes to the bin, its pictures go with … | StudyStoreTest: pictures go when nothing uses them any more, not before |
| PIC-10 Test: two lectures with different img/graph.png; one lecture with two imports that … | StudyStoreTest: pictures go when nothing uses them any more, not before |
| PIC-11 If the app stores files in another way today, that is a difference: tell the user … | By hand: Files are stored by their hash already |

## MATH

| Requirement | Tests |
| --- | --- |
| MATH-1 The app draws LaTeX in Study: $formula$ inside a line and $$formula$$ on its own line. … | StudyImportTest: all questions can be read, with pictures and formulas, and deleted |
| MATH-2 Use an existing library. Two candidates made for Compose Multiplatform on Android and … | StudyImportTest: all questions can be read, with pictures and formulas, and deleted |
| MATH-3 If a formula cannot be drawn, show its LaTeX text and go on. Never crash and never … | StudyRulesTest: HTML is plain text, and a broken formula is shown as it is written |
| MATH-4 If no library is good enough, tell the user. The way out is that Claude makes pictures … | By hand: Not needed: a library was found, docs/decisions/0011-formulas.md |
| MATH-5 Formulas are only for Study now. Text boxes in notes stay as they are. | StudyRulesTest: a text box in a note shows dollars and braces as they are typed |
| MATH-6 The app's own formula drawing (Formula.kt) is removed, and so are AI notes that are … | By hand: The own drawing is gone. The text notes stay until the user has looked on the tablet: HUMAN_TODO.md |

## FILE

| Requirement | Tests |
| --- | --- |
| FILE-5 The app gives every item its own permanent ID. IDs from the file are only used inside … | StudyRulesTest: the same file twice gives new items and mixes nothing up |
| FILE-6 The app remembers which key such as slides-1 stood for which PDF, also for split … | QuizPromptTest: every file gets a key, parts of one file belong together, and own notes get none<br>QuizPromptTest: a key keeps its meaning when files are added later<br>QuestionFileTest: a page in a split or combined file leads to the page of the original<br>StudyStoreTest: pages lead to the PDFs that were sent, and what is unclear is asked<br>StudyImportTest: with several PDFs the user says which one is meant, and missing pages are listed |

## IMP

| Requirement | Tests |
| --- | --- |
| IMP-1 "Import" in the box "Quiz" adds only questions, and "Import" in the box "Flashcards" … | StudyStoreTest: an import adds questions with their pictures and changes nothing else<br>DropIntoTest: several zips are checked one after the other<br>ShareTest: several question files come one after the other, each with the normal check<br>StudyImportTest: questions are checked, added and taken back<br>StudyImportTest: each box takes only its own kind, also from a file that has both |
| IMP-2 The app checks everything first and changes nothing until the user confirms. A window … | StudyStoreTest: pages lead to the PDFs that were sent, and what is unclear is asked<br>StudyImportTest: questions are checked, added and taken back<br>StudyImportTest: with several PDFs the user says which one is meant, and missing pages are listed |
| IMP-3 Similar questions are not looked for. All questions of a file are added, and the user … | StudyRulesTest: the same file twice gives new items and mixes nothing up |
| IMP-4 If the file is broken, nothing is imported. The window says "This file can't be … | QuestionFileTest: the broken file gives exactly the three problems<br>QuestionFileTest: every kind of mistake is named with its item<br>StudyImportTest: a broken file changes nothing and says exactly what is wrong |
| IMP-5 An import is one undo step. After it, a message says "12 questions added" or "10 … | StudyImportTest: questions are checked, added and taken back<br>StudyImportTest: each box takes only its own kind, also from a file that has both<br>StudyImportTest: an import of both kinds from version 2_0_0 says so in both boxes |

## DEL

| Requirement | Tests |
| --- | --- |
| DEL-1 "Delete question" is in the "..." menu of a question, after answering and in the list … | QuizPromptTest: more questions name what is there and what is often wrong<br>StudyStoreTest: pictures go when nothing uses them any more, not before<br>StudyStoreTest: after 30 days a question is gone, and restoring before brings back its progress<br>StudyImportTest: all questions or all flashcards are deleted at once, undone, and restored from the bin<br>StudyImportTest: all questions can be read, with pictures and formulas, and deleted<br>StudySessionTest: resetting asks, can be undone, and a question can be deleted after answering |
| DEL-2 "..." on a quiz or a deck has "Show all questions": a simple list with type, known and … | StudyImportTest: all questions can be read, with pictures and formulas, and deleted |
| DEL-3 "..." on a quiz or a deck has "Delete all questions" or "Delete all flashcards". It … | StudyImportTest: all questions or all flashcards are deleted at once, undone, and restored from the bin<br>StudyImportTest: an import of both kinds loses only the kind that was deleted |

## IMP

| Requirement | Tests |
| --- | --- |
| IMP-6 If the lecture had finished and left the queue, ask "Study the new ones?" with "Yes" … | StudyImportTest: when everything was learned, the app asks whether to study the new ones |
| IMP-7 An import never changes existing items, answers or progress. A test must prove it. | StudyStoreTest: an import adds questions with their pictures and changes nothing else |
| IMP-8 Treat the file as untrusted: limit size and number of files, ignore paths that leave … | QuestionFileTest: a zip can neither write outside its folder nor fill the disk |

## LEARN

| Requirement | Tests |
| --- | --- |
| LEARN-1 For every item, the first answer of a study day changes its state, and a wrong answer … | LearningRulesTest: every case of the file<br>LearningRulesTest: the example with 25 items<br>LearningRulesTest: a day ends at 4 in the morning, also when the clocks change and when travelling<br>LearningRulesTest: a wrong answer counts at any time of the day, a right one only first<br>StudySessionTest: a wrong answer comes back at the end, and the next start goes on with what is left |
| LEARN-2 A right answer before the item is due does not count as the second one. Practicing on … | LearningRulesTest: every case of the file<br>StudyPageTest: when everything is done, it can be practiced again, and right answers change nothing |
| LEARN-3 Days are counted from the real answer. Skipped days are harmless: the item waits, and … | LearningRulesTest: every case of the file |
| LEARN-4 A learned item stays learned until a wrong answer in later practice. Then it is due … | LearningRulesTest: every case of the file |
| LEARN-5 What counts as right: | LearningRulesTest: numbers and texts that are typed<br>StudySessionTest: a whole quiz with every type of question |
| LEARN-6 If the user changes the score of an open answer, the new score counts from the time of … | StudyStoreTest: the first answer starts a lecture, and a grade counts from the time of its answer |
| LEARN-7 The state is always calculated from the list of answers. Never store a percentage or a … | LearningRulesTest: every case of the file |

## SES

| Requirement | Tests |
| --- | --- |
| SES-1 First everything that was due earlier or today, oldest first. Then new items, lecture … | LearningRulesTest: due items come first, the oldest at the beginning, then new ones by lecture |
| SES-2 Options, pairs and steps are shuffled each time, except with fixedOrder. Steps never … | LearningRulesTest: steps never start in the right order<br>StudySessionTest: steps are dragged, and with the arrows moved |
| SES-3 A wrong item goes to the end of the session and repeats until it is right. After three … | LearningRulesTest: a wrong item goes to the end until it is right, and after three misses it leaves<br>StudySessionTest: a whole quiz with every type of question<br>StudySessionTest: a wrong answer comes back at the end, and the next start goes on with what is left |
| SES-4 Leaving is possible at any time. Every answer is saved at once. The next start … | StudySessionTest: a whole quiz with every type of question |
| SES-6 Nobody is locked out: when nothing is left for today, Study offers "Practice" for the … | StudyPageTest: when everything is done, it can be practiced again, and right answers change nothing |
| SES-5 Starting from a lecture asks nothing if something is due: it starts with that. If … | LearningRulesTest: what is due in a lecture, weak topics, and starting again<br>StudySessionTest: the keyboard is enough for a whole quiz and for cards |

## TODAY

| Requirement | Tests |
| --- | --- |
| TODAY-1 A subject's list for today holds everything due today or earlier, and all new items of … | LearningRulesTest: the example with 25 items<br>LearningRulesTest: without a started lecture the first one with questions counts<br>StudyStoreTest: the first answer starts a lecture, and a grade counts from the time of its answer |
| TODAY-2 An item is done for today when it was right today, also on a second try, when a card … | LearningRulesTest: three misses finish an item for today |
| TODAY-3 Today's percentage is done items divided by the list. It never goes down during the … | LearningRulesTest: what comes later on the same day is extra, and the rest joins the next day<br>LearningRulesTest: a reset begins today's work again at 0<br>LearningRulesTest: what was practiced before the lecture was started is part of its list<br>LearningRulesTest: today's percentage never goes down, whatever the user does except a reset |
| TODAY-4 The Study card is always on Home. While no lecture is in Study, it says "Nothing is in … | StudyPageTest: the card on Home, the Study page and its numbers |

## GOAL

| Requirement | Tests |
| --- | --- |
| GOAL-1 The goal is minutes per day for all subjects together. It starts at 30 and changes in … | StudyPageTest: a second press right after the first was saved is not lost<br>StudyPageTest: the goal and the limits are changed in Study and in Settings<br>StudyPageTest: the numbers shown are always those of the last change |
| GOAL-2 Time counts only inside a quiz or a deck, also while looking at a slide from there. … | LearningRulesTest: the clock stops after a minute without input and at once in the background<br>StudySessionTest: time counts only in a quiz and is saved for the lecture |
| GOAL-3 After one minute without touch, pen, mouse or key, the clock stops until the next … | LearningRulesTest: the clock stops after a minute without input and at once in the background<br>StudySessionTest: time counts only in a quiz and is saved for the lecture |
| GOAL-4 Time can be split over the day and over both devices. More than the goal is shown as … | LearningRulesTest: the clock stops after a minute without input and at once in the background<br>StudyStoreTest: time past 4 in the morning belongs to two days, drafts stay on the device, and days can be skipped |
| GOAL-5 When the goal is reached, wait until the current item is finished, then show "Goal … | StudyPageTest: the goal is said once a day, after the item, and Stop goes Home |
| GOAL-6 If everything is finished before the goal, the goal counts as done: "All done for … | StudyPageTest: a finished subject, everything finished, and the next lecture |
| GOAL-7 When a subject is finished and others are not, ask: "Databases is done for today. Go … | StudyPageTest: a finished subject, everything finished, and the next lecture |

## PROG

| Requirement | Tests |
| --- | --- |
| PROG-1 Study shows four numbers for every subject, always visible: | LearningRulesTest: the example with 25 items<br>StudyPageTest: the card on Home, the Study page and its numbers |
| PROG-2 The same numbers appear on three levels: all subjects, the lectures of one subject, … | StudyPageTest: the card on Home, the Study page and its numbers |
| PROG-3 The percentages of a subject cover all items of lectures that were started, including … | LearningRulesTest: a subject counts started and finished lectures, not removed ones |
| PROG-4 When a lecture starts, the subject's percentages drop because of unseen items. Mark it … | LearningRulesTest: a subject counts started and finished lectures, not removed ones<br>StudyPageTest: the card on Home, the Study page and its numbers |
| PROG-5 "Today" and "This week" switch the table. This week shows time, and known and learned … | StudyPageTest: the card on Home, the Study page and its numbers |
| PROG-6 Show 100% only if really everything is reached, and 0% only if nothing is. | LearningRulesTest: 100 percent only for everything and 0 only for nothing |
| PROG-8 A second switch chooses what the tables count: "Combined", "Quiz" or "Flashcards". It … | StudyStoreTest: time that another device already saved with its kind counts after the update from 2_0_1<br>StudyPageTest: the tables count the quiz, the flashcards, or both<br>StudyPageTest: both switches fit on the tablet, upright and across, and in a small window |
| PROG-7 Below the table: "Known: your last answer was right. Learned: right on two different … | StudyPageTest: the card on Home, the Study page and its numbers |

## SUB

| Requirement | Tests |
| --- | --- |
| SUB-1 "Mark as subject" and "Remove subject mark" are in the "..." menu of folders and in a … | StudyPageTest: a folder becomes a subject and shows it everywhere |
| SUB-2 A lecture belongs to the nearest marked folder above it. | StudyStoreTest: the queue keeps its order, and a lecture that moves goes to the end<br>StudyPageTest: a folder becomes a subject and shows it everywhere |
| SUB-3 "Add to Study" on a lecture without a subject asks "Which folder is the subject?" and … | StudyPageTest: a lecture is added to Study, and its bar says where it is |

## QUEUE

| Requirement | Tests |
| --- | --- |
| QUEUE-1 Lectures are added by hand, one from the lecture or several from the subject in Study. … | StudyStoreTest: the queue keeps its order, and a lecture that moves goes to the end<br>StudyPageTest: lectures are added, moved and removed |
| QUEUE-2 The queue is on the subject's page in Study. Each row has a handle, name, numbers, … | StudyStoreTest: the queue keeps its order, and a lecture that moves goes to the end<br>StudyPageTest: lectures are added, moved and removed |
| QUEUE-3 States: Learning (started), Up next (the first one not started), Waiting (the others). … | LearningRulesTest: without a started lecture the first one with questions counts<br>StudyPageTest: lectures are added, moved and removed |
| QUEUE-4 Removing shows "Removed. Progress is kept." with "Undo". | StudyStoreTest: the queue keeps its order, and a lecture that moves goes to the end<br>StudyPageTest: lectures are added, moved and removed |
| QUEUE-5 "Start now" works on every lecture. If the last started lecture is below the limit, … | StudyPageTest: starting early gives advice and never locks |
| QUEUE-6 The app offers the next lecture when the lecture started last is at least 80% known … | LearningRulesTest: the next lecture is offered at 80 percent and after two days<br>StudyPageTest: a finished subject, everything finished, and the next lecture |
| QUEUE-7 If two or more lectures wait although the limit is reached, the subject says "2 … | LearningRulesTest: the next lecture is offered at 80 percent and after two days |
| QUEUE-8 80% is a setting per subject. | StudyPageTest: a second press right after the first was saved is not lost<br>StudyPageTest: the goal and the limits are changed in Study and in Settings |
| QUEUE-9 A lecture leaves the queue when all its items are learned. 100% known is not enough. A … | LearningRulesTest: the next lecture is offered at 80 percent and after two days<br>StudyPageTest: a learned lecture leaves the queue, and Keep it puts it back |

## RESET

| Requirement | Tests |
| --- | --- |
| RESET-1 Every quiz and every deck has "Reset". It asks first, offers to include the other one, … | LearningRulesTest: a reset begins today's work again at 0<br>LearningRulesTest: what is due in a lecture, weak topics, and starting again<br>StudySessionTest: resetting asks, can be undone, and a question can be deleted after answering |

## SRC

| Requirement | Tests |
| --- | --- |
| SRC-1 "Show slide 34" opens a simple viewer in a window on top of the quiz. (Decided … | StudySessionTest: the slides open on the right page over the quiz, and nothing in it changes |
| SRC-2 The source buttons appear only after answering, and for cards only on the back. The … | StudySessionTest: the slides open on the right page over the quiz, and nothing in it changes |
| SRC-3 If a lecture has several PDFs of a kind, the window shows the file name. | StudySessionTest: the slides open on the right page over the quiz, and nothing in it changes |
| SRC-4 If the PDF is in the bin, not on this device yet or was deleted, say so in its place. … | StudySessionTest: the slides open on the right page over the quiz, and nothing in it changes |
| SRC-5 Own notes are never a source, also not later. If an item is marked onlyInNotes, the … | StudyImportTest: all questions can be read, with pictures and formulas, and deleted |

## CARD

| Requirement | Tests |
| --- | --- |
| CARD-1 A "?" button next to the four buttons opens a small window. (Decided 2026-12-30.) | StudySessionTest: flashcards are turned and rated, and the buttons say what really happens |

## GRADE

| Requirement | Tests |
| --- | --- |
| GRADE-1 Only grading an open answer contacts an AI service. Nothing else in the app does, and … | RequirementsTest: the app talks to Microsoft and the releases page only, and to Anthropic from one place |
| GRADE-2 The key stays only on the device where it was entered. The user asked for this clearly. | GradingTest: testing the key asks for no answer<br>GradingUiTest: a key that is entered while the app still reads the old one stays visible<br>GradingUiTest: the key in Settings, and grading without it<br>GradingUiTest: the key is in no database, backup, export, error report or clipboard |
| GRADE-3 Use Anthropic's Messages API with Claude Haiku 5.5 (model name claude-haiku-5-5, not … | GradingTest: only the question, the points and the answer are sent, as the documentation wants it |
| GRADE-4 Send only: the question, the model answer, the points, context and the user's answer. … | GradingTest: only the question, the points and the answer are sent, as the documentation wants it<br>GradingUiTest: an answer is saved, graded and can be changed |
| GRADE-5 Ask for structured data, not for free text: for every point full, partly or none, and … | GradingTest: only the question, the points and the answer are sent, as the documentation wants it |
| GRADE-6 The app calculates the score itself, so that it is consistent: full = all points, … | GradingTest: the app calculates the score |
| GRADE-7 Show the score, for example "5 of 10", and up to four boxes: Correct, Could say more, … | GradingUiTest: an answer is saved, graded and can be changed |
| GRADE-8 While waiting: "Haiku is reading your answer..." with a turning sign. After 20 … | StudyStoreTest: the first answer starts a lecture, and a grade counts from the time of its answer<br>GradingUiTest: an answer is saved, graded and can be changed<br>GradingUiTest: without internet the user goes on, and the grade comes later and only once<br>GradingUiTest: Ctrl+Enter sends an open answer, and Enter goes on, also without a grade |
| GRADE-9 Without a key, an open question still works: the user sees the model answer and the … | GradingUiTest: the key in Settings, and grading without it<br>StudySessionTest: a whole quiz with every type of question |
| GRADE-10 Clear messages for a wrong key, no credit left and too many requests. Try again by … | GradingTest: every kind of problem is told apart, and none of them contains the key<br>GradingTest: a refusal and an incomplete grade are not asked again<br>GradingUiTest: without internet the user goes on, and the grade comes later and only once<br>GradingUiTest: a wrong key and an empty account are said clearly, and the user can score alone<br>GradingUiTest: an unexpected error opens the pop-up, and the answer waits |
| GRADE-12 The text of an open answer that was not checked yet is kept on the device, as quickly … | StudyStoreTest: time past 4 in the morning belongs to two days, drafts stay on the device, and days can be skipped<br>StudySessionTest: what was typed is there again, also after a slide or another question |
| GRADE-11 An answer costs about $0.0005 by estimate. Settings shows how many answers were graded … | GradingUiTest: the key in Settings, and grading without it<br>GradingUiTest: small amounts are readable |

## DATA

| Requirement | Tests |
| --- | --- |
| DATA-1 Everything goes through the app's normal way of writing: an entry in the log and the … | StudyStoreTest: the database and the simulator agree about Study too |
| DATA-2 Store items and answers separately. An import can never touch an answer. | By hand: The tables in Notes.sq, docs/decisions/0010-study-data.md |
| DATA-3 If both devices changed something: | StudyStoreTest: two devices that worked offline show exactly the same, in whatever order they sync<br>StudyStoreTest: a removed import stays removed, and a reset stays a reset |
| DATA-4 A question file with its pictures syncs like other files. A quiz without its pictures … | OlderVersionsTest: an older version understands a deletion that says what the device knew, and the other way round<br>StudyRulesTest: a picture that is not there yet is described, and the quiz works |
| DATA-5 Nothing in Study needs the internet, except grading. | RequirementsTest: the app talks to Microsoft and the releases page only, and to Anthropic from one place |
| DATA-6 A lecture in the bin disappears from Study. Restoring it brings back its questions, … | StudyRulesTest: a lecture in the bin disappears from Study, and comes back with its progress and its place |
| DATA-7 Backups include all of this. "Export everything" adds the questions as JSON with their … | StudyExportTest: the export has the questions with their pictures, and the answers as a table<br>StudyExportTest: two pictures with the same name keep apart in the export |
| DATA-8 Back up before the database change, and test it with a copy of a filled database from … | StudyStoreTest: a filled database from version 0_15_3 opens, loses nothing and gets the new tables<br>StudyStoreTest: time that another device already saved with its kind counts after the update from 2_0_1 |
| DATA-9 Opening Study with 3 subjects, 100 lectures, 3,000 items and 30,000 answers takes less … | StudyStoreTest: 3 subjects, 100 lectures, 3000 items and 30000 answers are calculated quickly |
| DATA-10 The repository is public. Never commit real question files, real lecture names, keys … | By hand: `scripts/secret-scan.sh` before every commit, and the test files are invented |
| DATA-11 Update SPEC.md, ARCHITECTURE.md, the help page and the app description where Study … | By hand: Read by hand on 2026-12-31 |

## TEST

| Requirement | Tests |
| --- | --- |
| TEST-1 Make a subject that is so easy that the user can test the module without thinking. The … | TestSubject: every answer of the test subject is right and on the page that is linked |
| TEST-2 Each lecture gets a small slides PDF (about 5 pages), a small AI note PDF (about 2 … | TestSubject: every answer of the test subject is right and on the page that is linked |
| TEST-3 Every source link points to a page that really shows the answer, so that "Show slide" … | TestSubject: every answer of the test subject is right and on the page that is linked |
| TEST-4 Also make a second zip of each kind for Lecture 1, to test "More questions" and that … | TestSubject: every answer of the test subject is right and on the page that is linked |
| TEST-5 Have the files ready in step 2, in testdata/study/test-subject/. Tell the user step by … | GradingUiTest: the key is in no database, backup, export, error report or clipboard<br>By hand: The files are in testdata/study/test-subject: HUMAN_TODO.md |
| TEST-6 Waiting for days makes testing slow. Give the user a way to try the learning rules … | StudyStoreTest: time past 4 in the morning belongs to two days, drafts stay on the device, and days can be skipped |

# Phone (docs/PHONE.md)

## SYNC3

| Requirement | Tests |
| --- | --- |
| SYNC3-1 Search the code, the texts and the tests for everything that assumes two devices. … | By hand: Read by hand on 2026-12-31, the findings are in docs/PHONE.md, section 9 |
| SYNC3-3 Adding the phone to a OneDrive folder that is already full must not change anything … | By hand: SyncTest and BackupTest start with devices that join later |
| SYNC3-4 Automatic tests with three simulated devices, in different orders and with long … | By hand: SyncTest, ChaosTest, FilesTrackTest, DeletionWatchTest and BackupTest, all with three devices |
| SYNC3-5 The user has not signed in to OneDrive on the phone yet and waits for your OK. Before … | By hand: The order for the user: HUMAN_TODO.md |

## DATA3

| Requirement | Tests |
| --- | --- |
| DATA3-1 Without Wi-Fi, the app asks before it uses mobile data, for uploads and for downloads. … | FilesTrackTest: without Wi-Fi nothing large moves before the user agrees, and notes and small pictures go at once<br>FilesTrackTest: when the Wi-Fi is lost in the middle of a file, it stops and asks, in both directions<br>FilesTrackTest: the first day without Wi-Fi asks before it gets all notes at once<br>FilesTrackTest: many small files together ask too<br>UpdateTest: a new version waits for Wi-Fi, or for the user<br>SyncUiTest: it asks once for everything that waits, and the status line leads back to the question |

## SYNC3

| Requirement | Tests |
| --- | --- |
| SYNC3-7 Large uploads such as recordings continue when the app is in the background or the … | By hand: `scripts/try_phone.py` on the emulator: the recording arrives while the app is in the background, with a notification |
| SYNC3-8 No quick sync on the phone: no button, no pairing, no entry in Settings or Help. Build … | SyncUiTest: there is no quick sync on a phone |

## BACK

| Requirement | Tests |
| --- | --- |
| BACK-1 Once per study day, for all devices together. The first device that is open after 4:00 … | BackupTest: one backup a day for all devices, and the oldest is always about a week old |
| BACK-2 Keep the last 2 days, and one that is about a week old. Remove older ones only after … | BackupTest: one backup a day for all devices, and the oldest is always about a week old |
| BACK-3 It has its own folder that sync, tidying up and deleting never touch. | BackupTest: a file that a backup needs stays, although it was deleted for good, and comes back with it |
| BACK-4 It contains everything needed to get all notes, questions, answers and progress back. … | BackupTest: a file that a backup needs stays, although it was deleted for good, and comes back with it |
| BACK-5 Each device keeps only one daily backup, the newest, instead of seven. The app repairs … | SqlStoreTest: more daily backups than one, from an older version, are removed at every start and not only with the next new one<br>SqlStoreTest: only the newest daily backup is kept, and it is complete |
| BACK-6 No keys or sign-in data in a backup. | BackupTest: a damaged backup or a lost connection changes nothing, and there is no key in a backup |
| BACK-7 Settings gets "Restore a backup": a list with date, device and size, then a clear … | BackupTest: going back to any state brings everything back exactly, and going forward again too<br>BackupTest: restoring with three devices ends the same everywhere, and old changes of one that was offline do not undo it<br>BackupTest: a damaged backup or a lost connection changes nothing, and there is no key in a backup<br>SyncUiTest: a backup is chosen by its day, device and size, with a clear question and a way back |
| BACK-8 Restoring has the same result on all devices, and old changes from another device must … | BackupTest: going back to any state brings everything back exactly, and going forward again too<br>BackupTest: restoring with three devices ends the same everywhere, and old changes of one that was offline do not undo it |
| BACK-9 A backup never uses mobile data and never asks. It waits for Wi-Fi, or another device … | BackupTest: one backup a day for all devices, and the oldest is always about a week old |

## LAY

| Requirement | Tests |
| --- | --- |
| LAY-1 One app and one APK for tablet and phone. The layout depends on the available width, … | By hand: PhoneTest: the layout only gets the room, never the device |
| LAY-2 Nothing changes on the tablet and the laptop, except where the user agrees. | By hand: PhoneTest compares the tablet, and all older pictures and tests still pass |
| LAY-3 Upright and sideways both work. Content keeps clear of the camera, the rounded corners … | PhoneTest: every place fits an upright phone, and its name can be read<br>PhoneTest: the window for prompts with its MD files fits an upright phone<br>PhoneTest: sideways everything fits too, and nothing changes on a tablet<br>PhoneTest: Study, a subject and a lecture with questions fit an upright phone<br>PhoneTest: every type of question and the cards can be done with one hand<br>PhoneTest: a card and a question fit when the phone is held sideways<br>PhoneTest: a PDF gets the whole height sideways, and pressing it brings the bars back |
| LAY-4 Nothing is cut off with a larger font size set in Android. Long names get shortened … | PhoneTest: every place fits an upright phone, and its name can be read |

## NOTE

| Requirement | Tests |
| --- | --- |
| NOTE-1 A page opens fit to the width. Zoom and scroll as on the tablet. | PhoneTest: a note on an upright phone has all its tools, and the open notes behind one button |
| NOTE-2 Tabs need too much room. Show Back, Home, Folders, the name of the open note, and a … | PhoneTest: a note on an upright phone has all its tools, and the open notes behind one button |
| NOTE-3 The toolbar keeps the same order, and what does not fit moves into "More", as today. … | PhoneTest: a note on an upright phone has all its tools, and the open notes behind one button |
| NOTE-4 Panels for shapes, slides and pages come up from the bottom, because there is no room … | PhoneTest: the panels of a note come up from the bottom |
| NOTE-5 The open text box must stay visible above the keyboard. On the tablet the keyboard can … | PhoneTest: the line that is being typed stays above the keyboard |

## PEN

| Requirement | Tests |
| --- | --- |
| PEN-1 The S Pen and its button work as on the tablet: draw, hold the button to erase. The … | By hand: The button is read from the touch event, without Bluetooth: PenLayer.android.kt. The real phone: HUMAN_TODO.md |
| PEN-2 Pen settings belong to the device, as today, so the phone has its own. | By hand: Settings are kept per device: PrefsTest |

## SHARE

| Requirement | Tests |
| --- | --- |
| SHARE-1 Recordings, PDFs and question files can be imported with the normal buttons, as on the … | By hand: The same buttons as before: LectureToolsTest, StudyImportTest |
| SHARE-2 The app also appears in Android's share menu, on phone and tablet. The user shares a … | ShareTest: a recording goes into the lecture that was used last, and the file stays as it is<br>ShareTest: for a PDF it asks what it is, and a new lecture gets a name and a folder<br>ShareTest: several question files come one after the other, each with the normal check<br>ShareTest: something else is refused in plain words |
| SHARE-3 "Get files for AI" opens the share menu, as on the tablet, so that the files can go to … | By hand: Unchanged: `handOver` in AndroidPlatform.kt |
