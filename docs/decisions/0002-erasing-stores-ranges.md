# 2. Erasing stores ranges on the original stroke

**Context.** ARCHITECTURE.md planned that erasing part of a stroke deletes it and adds the remaining pieces. When both devices erase different parts of the same stroke, each device's pieces still contain what the other one erased. After syncing, erased ink would be back. That breaks MERGE-3.

**Decision.** An erasure says which places of the original stroke are gone (`point number · 65536 + fraction`). The ranges of both devices are united. Cutting at a page edge works the same way, for ink and for drawn shapes. Undo takes back the operation.

**Consequences.** Merging is always exact, and erasing stores a few bytes instead of new strokes. The lasso can select a single piece: only then does that piece become a stroke of its own.
