# 6. Recordings and AI notes

**Decision.**
- The tablet records AAC as an ADTS stream, 64 kbit/s, one channel. Every part of such a stream can be played alone, unlike M4A, which needs its index at the end. The file is pushed to the disk every three seconds. After stopping it is packed into M4A without encoding it again. After a crash the same happens at the next start.
- Windows plays with JavaFX, because it is maintained, plays M4A, MP3 and WAV and changes the speed without changing the pitch. Its native files go into the app's folder.
- AI notes are stored as the pasted text. `org.jetbrains:markdown` reads the Markdown. Formulas are drawn by a small renderer of our own (`Formula.kt`), because the known libraries need a web view or are no longer maintained. It knows the part of LaTeX that such answers use, and shows anything else as it was written.

**Changed on 2026-12-27 (version 0.13).** The user does not want the app to record. The recorder, its service and the permissions are gone. `TabletLeftRecordings` still finds what an interrupted recording left behind.

The player shows real sound waves (`Waves`, 50 values per second; since version 0.15 only of the 30 seconds that are shown). Android decodes with its own `MediaCodec`. On Windows, Java reads WAV and AIFF, and Media Foundation reads everything else. It is part of Windows and already plays these files, so no old or unmaintained decoder library is needed. Its objects are called through JNA (`SoundReader`), which the app has anyway for the protected secrets.

**Changed on 2026-12-31.** Formulas are drawn by a library now, see decision 11.
