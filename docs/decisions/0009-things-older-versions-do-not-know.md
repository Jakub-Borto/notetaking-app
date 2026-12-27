# 9. Things that older versions of the app do not know

**Context.** The two devices are updated at different times. A new version can send something that the other device has never heard of. It must not fail there, nothing may be lost, and after its own update that device has to show the same.

**Decision.**

- **A whiteboard is an ordinary custom page with a size that no other page can have** (`Edits.BOARD`). A new page type would have been unreadable for version 0.11, and with it the whole sync. This way 0.11 shows a very large custom page and can even write on it. If it resizes the page, newer versions ignore that.
- **The order of folders is a new kind of operation** (`NodeOrder`). Older versions keep operations of unknown kinds in the log and pass them on, but do not use them. Until now they would never have been used, not even after the update. So every start now looks at the operations of later kinds that were added since the last start and applies them (`Reducer.catchUp`). Applying one twice changes nothing.
- `NodeOrder` names the folder it is meant for. When a folder is moved elsewhere, its old place does not count there.

**Consequences.** New kinds of operations must be added to `Change.LATER`. Values may never be added to an existing enum that is stored in operations.
