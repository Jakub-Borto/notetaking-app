# 4. How OneDrive sync works

**Context.** Two devices, one app folder, connections that fail at any moment, and nothing may ever be lost.

**Decision.**
- Each device writes its operations into its own files and never changes them. An upload fails when the name exists, so repeating it after a lost answer is harmless.
- One round does everything: upload, download, pictures and PDFs, report, tidy up. It keeps no plan of its own. What is missing is worked out from the list of files and the database each time, so it can stop anywhere and simply run again.
- Operation files start with a checksum. A damaged or half file is never applied.
- Snapshots contain all operations in a few files with a list, not a database file as first planned in ARCHITECTURE.md. They go through the same merging as everything else, so a new device, a returning device and a normal sync use the same tested code.
- A device deletes its own operation files only when a snapshot that was read back contains them and every device in use has received them.
- After something was deleted for good, a new snapshot without it is made, at most once a day, and older ones with it are removed.
- Pictures and PDFs are uploaded after the operations that mention them. A file in OneDrive is only deleted after it was unused for ten minutes on a device that knows everything the others know.
- OneDrive is checked on start, when a folder, lecture or note is opened, and when the user comes back to the window (at most every 10 seconds per place). There is no polling in the background.

**Consequences.** `data/onedrive` has a pretended OneDrive that is slow, fails, limits requests and cuts connections before, during and after an answer. 400 random histories per test run, with restarts and failures, always end with identical devices.
