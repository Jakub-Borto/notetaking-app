# 11. Formulas are drawn by RaTeX

**Context.** Questions and flashcards need formulas (MATH-1). The app had a small drawing of its own for old AI notes. The user decided for a library and, after seeing test pictures of two of them on both devices, for RaTeX (`io.github.darriousliu:ratex`, MIT).

**Decision.**

- RaTeX draws all formulas, also those in AI notes that are still text. Our own drawing is gone.
- It knows the mathematical part of LaTeX, as KaTeX does. What it does not know is shown as it was written, and the import lists it with the reason.
- **Its letters must be loaded before anything is drawn.** Otherwise it draws only lines, without any error. Until `Formulas.isReady`, a formula is shown as text. A test counts the drawn pixels.
- **On Windows its native part would be unpacked into `%LOCALAPPDATA%/RaTeX`**, which INST-1 forbids. RaTeX only does that when it finds the file in its own package. So the app leaves that package out, brings `ratex_ffi.dll` along under another name, puts it into `data/native/formulas` and tells JNA to look there (`Folders.kt`).

**Consequences.** Every update of RaTeX has to be checked for this again: `FoldersTest` fails when its Windows package comes back into the app. It is a small project; if it is given up, `Formula.kt` is the only file that knows it.
