# 6. Recordings and AI notes

**Decision.**
- The tablet records AAC as an ADTS stream, 64 kbit/s, one channel. Every part of such a stream can be played alone, unlike M4A, which needs its index at the end. The file is pushed to the disk every three seconds. After stopping it is packed into M4A without encoding it again. After a crash the same happens at the next start.
- Windows plays with JavaFX, because it is maintained, plays M4A, MP3 and WAV and changes the speed without changing the pitch. Its native files go into the app's folder.
- AI notes are stored as the pasted text. `org.jetbrains:markdown` reads the Markdown. Formulas are drawn by a small renderer of our own (`Formula.kt`), because the known libraries need a web view or are no longer maintained. It knows the part of LaTeX that such answers use, and shows anything else as it was written.
