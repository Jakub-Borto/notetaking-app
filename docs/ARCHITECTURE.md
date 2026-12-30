# Architecture

These are the starting decisions. If testing shows that one is wrong, change it, and write down why in `docs/decisions/`.

## Stack

| Part | Choice |
| --- | --- |
| Language | Kotlin Multiplatform, targets Android and desktop JVM (Windows) |
| Interface | Compose Multiplatform, shared screens |
| Live pen drawing on Android | Jetpack Ink (`androidx.ink`) with low-latency front-buffer rendering and motion prediction |
| Finished ink on both, live mouse ink on Windows | Our own shared renderer, using Skia |
| Database | SQLite in WAL mode, through SQLDelight |
| Network | Ktor client; Ktor WebSockets for quick sync |
| OneDrive | Microsoft Graph, sign-in with MSAL |
| Encryption | Google Tink; keys protected by DPAPI and Android Keystore |
| Tests | kotlin.test, property-based tests, Compose UI tests, Android Macrobenchmark |

**Known trap:** Jetpack Ink's non-Android version supports only Linux at the time of writing, so it cannot draw on Windows. Do not store Ink's own data format. Store our own points (below) and convert.

Kotlin was chosen after comparing it with Rust. The benchmark showed that creating objects during drawing causes missed frames, while reusing buffers does not. Kotlin is also slow the first time code runs, so warm up the pen code at start and ship a baseline profile on Android.

## Modules

```
core/domain         notes, pages, ink, operations, merge rules, geometry (pure Kotlin)
core/application    use cases, and the interfaces they need
data/storage        SQLite, operation log, migrations, backups
data/files          images, PDFs and recordings, stored by content hash
data/onedrive       Graph client and OneDrive sync
data/quicksync      pairing, discovery, direct connection
data/pdf            show, import and export PDFs
data/recording      playback and sound waves of recordings
data/secrets        encrypted keys and IDs
data/update         finding, checking and installing updates
ui/design           colors, type, icons, shared components
ui/canvas           page drawing, tiles, input, tools
ui/screens          Home, folder, lecture, note, bin, settings, help, dialogs
app/android         tablet app
app/desktop         Windows app
testkit             fakes, sample data, two-device simulator, fault injection
```

A test fails the build when a dependency points the wrong way.

## Coordinates and ink

- Unit: 1/100 mm, stored as integers. A4 is 21000 × 29700. One grid square is 500.
- Content coordinates never change. A page has a rectangle `(x0, y0, x1, y1)`. Resizing changes only the rectangle, so nothing on the page has to be rewritten. On a slide page the slide's top left corner is `(0, 0)`.
- A stroke record holds: ID, format version, color, creation time, bounding box, an optional transform, and the packed points.
- A point is x, y and thickness. The first point is stored in full, the following ones as differences, using zigzag and variable-length integers. Speed changes only make the numbers longer; nothing is limited or rounded further.
- Document the format in `docs/ink-format.md`, with test files. Every later version must read every earlier format.
- Moving, scaling or rotating a selection stores a transform, not new points.
- Erasing part of a stroke, or cutting it at a page edge, deletes that stroke and adds its remaining pieces in one group. Calculate the exact crossing point.
- Drawing outline and thickness come from one shared function, which the tablet, the laptop and the PDF export all use. If live Ink strokes visibly change when the pen lifts, adjust the brush until they do not.

## Database

- One database per device. Foreign keys on, WAL, `synchronous=FULL`, one writer thread.
- An append-only **operation log** plus **current-state tables**. Both change in the same transaction.
- An operation has: device ID, sequence number for that device, a hybrid logical clock, a group ID (one user action), the target, the kind, its payload, a format version, and `base`: the ID of the operation it replaces, where that matters.
- Kinds include: create, rename, move and color for folders, lectures and notes; prompts; add, delete, order, type and rectangle for pages; add, delete, transform and restyle for objects; text content; bin and restore; purge.
- Order of pages and objects uses fractional positions, so inserting never renumbers others.
- The spatial index is an R-tree or a tile table with bounding boxes.
- At start, run a quick integrity check in the background. If the database is damaged, keep the damaged file, restore from the newest good backup, reapply what can be read, and open the error pop-up.
- Files are written to a temporary name, flushed, renamed, and only then referenced.

Study (quizzes, flashcards, queue) uses the same log. See decision 10 and `docs/STUDY.md`.

## Merging

Rules are pure functions in `domain`. Applying the same operations in any order, any number of times, gives the same result.

- **Objects** (ink, shapes, images, text boxes): additions are always kept. Deletion is final, except that a text box survives if it was edited in a way the deleting device had not seen.
- **Single values** (position, size, name, color, prompt, page type): the latest hybrid clock wins, with the device ID breaking ties.
- **Text box content:** if an operation's `base` is not the value it meets, and neither came from the other, both are kept as a conflict pair.
- **Page rectangle:** the latest wins, then it grows to include unseen new objects from the other device (MERGE-6). A slide page always includes its slide.
- **Folders:** a move that would create a loop is ignored on every device.
- **Bin:** a deleted item takes its contents along. Restore and delete are ordered by clock.

**Received operations can have gaps.** Quick sync sends only the operations of one note, so a device can have operations 1 to 40 and 55 to 60 of the other. Track received sequence numbers as a set of ranges, never as "the highest number seen". The same operation can arrive through both routes; its ID (device and sequence number) makes the second one harmless.

## OneDrive

- Permission: `Files.ReadWrite.AppFolder` and offline access only. Personal Microsoft accounts (`consumers`). The registration is a public client without a secret, with `http://localhost` for the laptop. The tablet needs its own redirect address, made from the application ID and signing key; put the exact text in `HUMAN_TODO.md`.
- The client ID comes from Settings at runtime. It must not be needed at build time. Read it from `secrets/` for manual testing.
- Layout in the app folder:

```
v1/devices/<device>.json          name, app version, received ranges
v1/ops/<device>/<from>-<to>.bin   changes, never modified after upload
v1/files/<hash>                   images, PDFs, recordings
v1/snapshots/<time>-<device>.*    full copies, see decision 4
```

- Each device writes only its own operation files, so devices never overwrite each other. Uploads must fail if the name exists.
- List folders to find new files. The change-tracking API lists other permissions than the app folder one, so do not depend on it without testing it.
- Use resumable uploads for large files. Test them with the app-folder permission early, because it has had problems in the past.
- When many operation files have piled up, make a snapshot in the background. Delete operation files only after a snapshot contains them, the snapshot was verified, and every known device has received them. A device that was removed in Settings no longer counts.
- A new or empty device starts from the newest snapshot, then applies later operations.
- Respect rate limits (`Retry-After`) and use increasing waits. Checks on entering a folder are limited to one per place every 10 seconds.
- Do not encrypt the backup with an extra key: losing that key would mean losing the notes. The user's Microsoft account protects it.

## Quick sync

- **The tablet listens and the laptop connects.** This avoids the Windows firewall prompt, which may need administrator rights.
- Pairing: the laptop shows a QR code with a random 256-bit key and its device ID. The tablet scans it with the camera, using a bundled library without Google Play services. Offer typing a code as a fallback.
- Discovery: local network service discovery first, then the last known address, then an address the user types in.
- WebSocket with authenticated encryption. Derive fresh session keys from the pairing key on every connection, and reject repeated messages.
- On opening a note, both sides compare what they have for that note and send only what is missing. After that, finished edits go out at once.
- The connection only exists while the app is in use. It never blocks the pen.

## Drawing

- Android: the live stroke is drawn by Ink on the front buffer. When the pen lifts, the stroke goes into the tile cache without a visible jump.
- Tiles are drawn on background threads. New ink updates only the tiles it touches.
- Input handling, tile work, saving and syncing run on separate threads. The pen has the highest priority.
- Handle pen, finger and palm by tool type and cancel events. Support the hover events of the S Pen for labels.

## PDF

- Show pages with Android's built-in renderer on the tablet and PDFBox on the laptop, behind one interface.
- For export, choose one library that keeps original pages as vector content and adds vector ink and text on top. Test before deciding: rotated pages, crop boxes, mixed sizes, 200 pages, unusual fonts.
- Bundle the font so that text looks the same everywhere.

## Files on Windows

- Build an app folder with its own Java runtime. No installer.
- Native libraries often unpack themselves into the user profile or the system temp folder. Set their paths (SQLite, Skia, JNA and others) to `data/tmp`, and test that the app leaves nothing outside its folder.
- An update is unpacked next to the current version, checked, and swapped in after the app closes. The previous version stays until the next update has started successfully.
- Sign the update information with a key whose public half is in the app. The private half is a GitHub secret.

## GitHub

- One public repository for the code and the releases. The app reads new versions from its Releases page, without a token.
- Actions: build and test on every push (Linux and Windows), and publish on version tags.
- Secrets: the Android signing key and its passwords, and the update signing key. Publishing uses the token that Actions provides, with write access only in the release workflow.
- Workflows started by other people's pull requests must never get secrets or publish anything. Pin third-party actions to a full commit.
- Turn on GitHub's secret scanning and push protection.
- A secret scanner runs before each commit and in Actions. It also blocks client IDs, the user's name and email, and local folder paths.
- Create the signing key locally in `secrets/`, never in the repository. Put the backup steps in `HUMAN_TODO.md`. Losing it means the tablet app can never be updated again without uninstalling.
- Until the user has added the secrets, builds must still work locally.
