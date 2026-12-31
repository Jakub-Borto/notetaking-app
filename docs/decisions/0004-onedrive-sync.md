# 4. How OneDrive sync works

**Context.** Two devices, one app folder, connections that fail at any moment, and nothing may ever be lost.

**Decision.**
- Each device writes its operations into its own files and never changes them. An upload fails when the name exists, so repeating it after a lost answer is harmless.
- One round does everything: upload, download, report, tidy up, and then pictures, PDFs and recordings. Only one round at a time works on changes. Files have a track of their own since the phone: while they are on their way, the next rounds go on with changes, and between two files a round with something new gets its turn. It keeps no plan of its own. What is missing is worked out from the list of files and the database each time, so it can stop anywhere and simply run again.
- Operation files start with a checksum. A damaged or half file is never applied.
- Snapshots contain all operations in a few files with a list, not a database file as first planned in ARCHITECTURE.md. They go through the same merging as everything else, so a new device, a returning device and a normal sync use the same tested code.
- A device deletes its own operation files only when a snapshot that was read back contains them and every device in use has received them.
- A new snapshot is made when 150 operation files are not in one yet. Files that only wait for a device do not count: until 2.0.3 they did, and then every sync made a full copy while a device was away (found on 2026-12-31).
- Files wait for a device for 14 days, and at most the newest 500. After that it gets the snapshot, which has everything, so it loses nothing.
- After something was deleted for good, a new snapshot without it is made, at most once a day, and older ones with it are removed.
- Pictures and PDFs are uploaded after the operations that mention them. A file in OneDrive is only deleted when every device knows what this one knew when the file became unused, or after 30 days, and never in the first ten minutes.
- OneDrive is checked on start, when a folder, lecture or note is opened, and when the user comes back to the window (at most every 10 seconds per place). There is no polling in the background.

**Consequences.** `data/onedrive` has a pretended OneDrive that is slow, fails, limits requests and cuts connections before, during and after an answer. 400 random histories per test run, with restarts and failures, always end with identical devices.

**Deleted while another device had new work.** A deletion carries what the deleting device knew (`Change.Bin.seen`, new after 3.0.0, older versions ignore it). `DeletionWatch` compares that with the own changes and asks the user. It listens to the store, so it works for OneDrive and quick sync alike. A deletion from an older version does not say what it knew: then only work that is newer than the deletion counts.
