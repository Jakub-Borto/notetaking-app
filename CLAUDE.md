# Notetaking App: rules for Claude Code

A personal study notes app for one person: pen on a Samsung Galaxy Tab S10+ (Android), keyboard and mouse on a Windows laptop.

Read these before you write code, and again at the start of every session:

1. `docs/SPEC.md`: what the app does. Every requirement has an ID, such as `INK-4`.
2. `docs/ARCHITECTURE.md`: how it is built.
3. `docs/PLAN.md`: the stages, the tests and when it is finished.
4. `prototype/index.html`: the clickable prototype. Open it in a browser and click through it. It decides layout, colors, icons and wording. Screenshots are in `prototype/screens/`.
5. `PROGRESS.md`, once it exists: where the last session stopped.

If two of these disagree, SPEC wins over the prototype, and the user's newest message wins over everything.

## Priorities, in order

When two goals conflict, the higher one wins.

1. Never lose the user's work.
2. Writing feels instant and smooth.
3. Sync is quick and predictable.
4. Everything else.

## Keep working until it is finished

- Work through every stage in `docs/PLAN.md` without stopping to ask for approval between stages. Finished means that every item in "Finished means" at the end of that file is true.
- Settle ordinary technical questions yourself. Record important ones in `docs/decisions/` as short notes: context, decision, consequences.
- If something needs the user (an account, a key, a real device, a payment), add it to `HUMAN_TODO.md` with exact steps, build against a fake, and continue with everything that does not depend on it. Never wait idle.
- Ask the user only when a choice would change what the app does, cannot be undone, and is not answered in the documents.
- After each stage, and before a session ends, update `PROGRESS.md`: what works, what was tested and how, what is left, known problems, next step. A new session must be able to continue from it alone.
- Commit small, working steps with clear messages. Push to the user's GitHub repository after each finished stage. **The repository is public:** everything you commit, including documents, test data and commit messages, can be read by anyone. Never force-push and never rewrite pushed history.
- Do not add features that are not in the SPEC. Put ideas in `docs/IDEAS.md`.

## Test every feature

- A feature is done only when automated tests cover its requirement IDs and pass, and you have run the app and used the feature yourself where the environment allows it.
- Write the test names so that they contain the requirement ID.
- Fix a bug by first writing a test that fails because of it.
- Never delete, skip or weaken a test to get a green build.
- Be honest about what was tested. Never claim that something was checked on the tablet, on the laptop or on campus Wi-Fi unless it was. Put those checks in `HUMAN_TODO.md`.

## Errors must be visible

The user debugs together with you, by copying the exact error into the chat. So:

- Never swallow an exception. An empty `catch`, or one that only logs, is a bug.
- Every unexpected error opens the big error pop-up described in SPEC section 12, with the full exact error and stack trace.
- Expected situations, such as being offline, are not errors. They appear in the status line.

## Hard rules

- **Local first.** No screen, edit or save waits for the network.
- **One write path.** Every change is an operation, written to the log and applied to the current state in one database transaction. Nothing else edits those tables.
- **Honest status.** "Saved" appears only after the commit. "Up to date" appears only after OneDrive has confirmed.
- **Nothing blocks the UI thread:** no disk, network, image, PDF or database work there.
- **No new objects while the pen is down.** Drawing buffers are created once and reused. A test enforces this.
- **Imported files are never modified.** PDFs, images and recordings stay byte for byte as they came in.
- **The live database never goes into OneDrive.** Only finished files that never change are uploaded.
- **Back up before every schema migration and every app update.**
- **No secrets in the repository, the builds or the logs.** No note content in logs or error reports. Before every push, check that nothing private is in it: keys, the client ID, the user's name, email or folder paths, real notes or real error reports. If a secret was ever pushed, stop, tell the user to replace it, and do not just delete the file.
- **No homemade cryptography.** Use a maintained, well-known library.
- **Nothing outside the app folder on Windows.** No installer, no registry entries, no files in AppData, the user profile or the system temp folder.

## Architecture rules

- Dependencies point inward: `app` → `ui`, `data` → `application` → `domain`.
- `domain` is pure Kotlin: no Android, Compose, database, network or file imports.
- `application` defines the interfaces it needs and `data` implements them.
- UI state flows down and events flow up.
- A build check fails when a module breaks these rules.
- Prefer simple code. Add an abstraction only for a second real use or a test.

## Language and tools

- Kotlin, with Compose Multiplatform. JDK 21, downloaded into `tools/` in this folder. The user's own Java versions must stay untouched.
- Android command-line tools and SDK, also in `tools/`. Do not install Android Studio.
- `tools/`, `secrets/` and all build output are in `.gitignore`.
- Use current stable library versions, pinned in one version catalog. Check the official documentation for APIs instead of relying on memory, especially Jetpack Ink, Compose Multiplatform, Microsoft Graph, MSAL and Android's installer and developer verification rules.
