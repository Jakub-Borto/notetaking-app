# Usability check

Every screen against the ten points of SPEC section 16. "Test" names an automated test that keeps it that way. Checked in the running apps on Windows and on the tablet emulator, and in the pictures that the tests make (`build/pictures`).

| # | Point | How the app does it | Where it was checked |
| --- | --- | --- | --- |
| 1 | System status | The status line on every screen says where the work is, and pressing it shows details. The active tool is highlighted. The circle shows what the eraser will take. | SAVE-3 |
| 2 | Real world | Folder, lecture, slide, note. Technical words only in the error pop-up and in "Keys and IDs", where Microsoft uses them too. | texts of all dialogs |
| 3 | Control | Undo and redo for everything on pages, bin, version history. Every dialog has Cancel or Close, and Escape or Back does the same. Exports and downloads can be cancelled. | INK-8, BIN-2, SAVE-4, PDF-7 |
| 4 | Consistency | The same screens, names and icons on both devices, because it is the same code. Windows shortcuts work as usual. | NAV-1, NAV-13 |
| 5 | Error prevention | Everything saves by itself. Palms and fingers never draw. A page cannot become smaller than its slide. A message warns after three days without a sync, and when the Windows folder is inside OneDrive. | PAGE-4, SET-5, INST-2 |
| 6 | Recognition | Previews of notes, pages and slides. Pens show their color and width. Folders and lectures with their own prompt have a speech bubble. Labels appear when hovering. | NAV-3, NAV-12, ORG-5 |
| 7 | Efficiency | S Pen button, right mouse button, saved pens, shortcuts, one press per slide or all at once, tabs. | INK-5, PDF-3, NAV-8 |
| 8 | Minimalism | The toolbar has only writing tools. What does not fit goes into "More", never pens, eraser, lasso, undo or redo. | UI-5 |
| 9 | Recovery | Messages say what happened, whether the notes are safe and what to do next. Unexpected errors can be copied as they are. | ERR-1 to ERR-8 |
| 10 | Help | A line below the toolbar explains a tool the first time and never covers the page. The help page can be searched. | HELP-1 |

## Study

Checked on 2026-12-31 in both running apps (the tablet as an emulator) and in the pictures of the tests. The user has not used it yet.

| # | How Study does it |
| --- | --- |
| 1 | Bar, "Question 3 of 11" and today's minutes are always visible in a quiz. Grading says that Haiku is reading, and later that the answer waits. |
| 2 | Known, learned, queue, for today. The words are explained below the table and in the help. |
| 3 | X, Escape and Back leave at any time, and everything answered is saved. Reset, removing from the queue and deleting a question can be undone. Starting a lecture early is advice, never a lock. |
| 4 | Buttons, cards and windows of the app. "Next" is always in the same place. |
| 5 | "Check answer" can only be pressed when there is an answer. The arrows and dragging do the same. Never two windows at once. |
| 6 | Each flashcard button says when the card comes back. Right and wrong have a word and a sign, not only a color. |
| 7 | A whole quiz works with the keyboard. "Continue" goes on where the user was. |
| 8 | One blue button per screen. |
| 9 | A broken file lists all its problems, to be copied into the chat. Problems with the key say what to do. |
| 10 | A tip in Study, the queue, a quiz and flashcards, "?" for the four buttons, seven help topics. |

## Found and changed

- After "Tablet not found?" the laptop showed a new pairing code, so the one already typed was worthless. The code now stays.
- A failed update was only a short message. It is a dialog now.
- Messages at the bottom covered the page number. They are higher now.
- After Android's permission page, "Install" had to be pressed again. It goes on by itself now.
- Swiping over the handles of a page resized it by accident. Fingers have to rest on a handle first.
- One unreadable image would have stopped "Export everything". It is listed now, and the rest is exported.

- Study: a quick second press on the minus of the goal did nothing. Every press counts now.
- Study: in a narrow window the name of the subject was cut off. The way to it ("Study >") goes first now.
- Study: an option with a picture could only be pressed next to the picture. It can be pressed everywhere now.

## Known and accepted

- Several buttons in Settings have the same text ("Show"). The line next to them says what they belong to.
- The laptop cannot take photos and the tablet cannot go back to an older version of the app. These buttons are not there.
