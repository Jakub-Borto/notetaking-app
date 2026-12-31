# 13. Backups in OneDrive, and going back to one

**Context.** The user wants a daily backup in OneDrive for all devices, and to go back to one. With three devices the result has to be the same everywhere, a device that was offline must not undo it, and nothing may be lost.

**Decision.**

- **A backup is a full copy of all changes**, in the format of the snapshots, in `v1/backups`. Sync and tidying up never touch that folder. The list (`BackupInfo`) is written last and read back. It also names every file that the backup needs.
- The first device whose automatic sync is complete after 4:00, with Wi-Fi, makes it. Two devices at the same moment can make two. That is harmless, the next day tidies up.
- Kept are the last two days and the first backup of this week and of the week before (weeks counted from a fixed day). So the oldest is always 7 to 13 days old.
- **Going back never replaces the database.** `Restorer` opens the backup as a store of its own, compares it with now, and writes the difference as new changes. What is missing comes back, what was changed gets its old value, what is new goes to the bin. Answers and study time stay. Other devices get it like any other change.
- The state from just before is saved as a backup too. "Undo" goes back to that one in the same way.
- **Changes from before the restoring that arrive later** are set back by the device that did the restoring, for 60 days. New notes and strokes in them stay.
- **Files:** one is only removed from OneDrive when every device knows that it was deleted, or 30 days have passed, and when no backup that is kept has it on its list. The lists are read again right before. If one cannot be read, nothing is removed.
- Each device keeps one daily backup of its own, because a damaged database must be repairable without internet.

**Consequences.** 6,000 random histories go back and forward again exactly (`BackupTest`). A place in the order of folders that was set by hand after the backup cannot be taken away, only changed.

**Known limits.** When something was deleted for good on a device that was offline, before the restoring, and that arrives later, it is gone. The backup still has it as long as it is kept. Version 3.0.0 and older do not know the backups and could remove files that one needs, so all devices need the new version first.
