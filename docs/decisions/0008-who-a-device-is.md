# 8. Copies of the notes, and a OneDrive folder that someone else changes

**Context.** Every change has the name of its device and a number, and every device takes each number only once. That is safe as long as the name is unique. It is not, when the folder of the app is copied or an old copy is put back: both use the same numbers for different changes. A test that does such things on purpose lost notes in half of its runs, while the app said "Up to date". It also showed that the app believed forever that a file it had once sent was still in OneDrive.

**Decision.**
- The app remembers which of its own numbers OneDrive certainly has (`sent`). Anything else with its name there is compared with its own changes. If it is not the same, or if another device knows numbers that are not here, this device takes a new name, and all changes that were not sent move to it (`Moved`). This happens in one transaction. Changes from open notes that still use the old name are translated when they are written.
- If this device's own report in OneDrive, or a file there that cannot be read, has numbers that it neither remembers sending nor can compare, it also takes a new name. (Added on 2026-12-31. `ChaosTest` with 320 histories of each kind found one in which an old copy was put back, its changes were gone from OneDrive, and both devices were "Up to date" with different notes.)
- When its own report is gone although it has sent one, OneDrive was emptied and nothing can be compared any more. It takes a new name for what was not sent yet. (Also found on 2026-12-31.)
- The database remembers its folder. In another folder it takes a new name at once, and what it does not know to be sent counts as not sent.
- Quick sync waits up to 10 seconds for the first look into OneDrive.
- What is in OneDrive is listed again in every round. What is missing is sent again: own changes and reported ones at once, others after ten minutes, because their device usually sends them itself.
- A damaged file is read twice, moved to `v1/damaged` and then counts as missing. Everything else goes on.
- Devices report only what they have really sent. When something reported is missing, the state is a problem and not "Up to date".

**Consequences.** `ChaosTest` plays all of this with the real database: 280 histories per run. After a name change, two versions of a text that are the same change can appear next to each other in rare cases. Nothing is lost then.

**Known limit.** Someone puts an old copy back, has no internet at all, and uses quick sync with a device that never got the changes made after that copy. Then the two devices can differ. OneDrive and the device that made them still have everything.
