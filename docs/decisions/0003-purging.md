# 3. How things are deleted for good

**Context.** After 30 days a deleted item is removed from both devices and from OneDrive. The other device may have been offline and have new work in it, and operations can arrive late, twice and with gaps.

**Decision.**
- A purge lists exactly which operations it knew. Those are void on every device, also when they arrive later. The state is always what the remaining operations add up to.
- If a device finds its own unknown work in a purged item, it writes the item again with everything it has, into the bin (BIN-5).
- A device may only purge when it has received everything without gaps. Otherwise it could know that something was restored, but not that it had been deleted before.
- The 30 days count from when a device learned about the deletion, on its own clock. A wrong clock on the other device can therefore not delete anything early.

**Consequences.** The simulator in `testkit` runs thousands of random histories including purges, and all devices always end up identical.
