# Speed

Targets from section 15 of the SPEC, measured on 2026-12-27 with version 0.9.0.

**Where:** a Windows 11 laptop, and an Android 16 emulator with the screen size of the Tab S10+ on the same laptop. **Emulator numbers are only a hint.** The real tablet still has to be checked (HUMAN_TODO.md).

| What | Target | Measured | How |
| --- | --- | --- | --- |
| Open the app to a usable Home, Windows | under 1 s | 0.93 to 1.0 s. The very first start of a version: 1.5 s | finished folder, notes with 40 MB, `scripts/measure_laptop.py` |
| Open the app to a usable Home, Android | under 1 s | 0.43 to 0.52 s (emulator) | `scripts/measure_tablet.py` |
| Open a note with 100 pages, first page visible | under 0.3 s | 0.02 to 0.03 s | `SpeedUiTest`, drawn by the processor |
| A blurred page becomes sharp | under 0.1 s | 0.012 to 0.016 s | `SpeedUiTest` |
| Paste a 12-megapixel image, something visible | under 0.5 s | 0.07 s | `SpeedUiTest` |
| Save a finished stroke | under 50 ms, same in a 500-page note | 1 ms, and 0.6 ms with 500 pages (95%: 5 and 0.8 ms) | `SpeedTest`, waits until the disk has it |
| Quick sync of 200 strokes, end to end | under 1 s | 0.61 s, of which 0.59 s is writing them one by one; a single stroke well under 0.1 s | `QuickSyncTest`, both ends on one computer |
| Study with 3 subjects, 100 lectures, 3,000 items and 30,000 answers | under 0.5 s on the tablet | 0.07 to 0.11 s (emulator), 0.06 s (laptop), of which at most 0.01 s while the screen is drawn | `scripts/try_big_study.py`, `StudyStoreTest` |
| Pen frames on time at 120 Hz | at least 99% | **not measured.** The emulator has 60 Hz and draws without a graphics chip. The user tested the same pen code four times on the tablet ("works like a charm", also on a page with 5,000 strokes) | HUMAN_TODO.md |

## Notes

- **PERF-1:** on the emulator, writing on a page with 5,000 strokes while a PDF was exported drew late frames (half of them over 16 ms), with and without the export alike. New ink does not wait for these frames: it is drawn on a separate low-latency layer. Whether the tablet has late frames too has to be seen there.
- **Windows start:** Java loads several thousand classes. A minute after the first start of a version, the app prepares a file with them in `data`, in a second process without a window that takes about 10 seconds. From then on it starts in under a second. `data/logs/start-times.txt` shows where the time of the last start went.
- The tests check wider limits than the targets, because they run next to other tests and on slow computers at GitHub.
