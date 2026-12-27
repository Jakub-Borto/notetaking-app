# 1. Our own renderer on the front buffer, with Jetpack Ink as the alternative

**Status:** decided. The user tried both on the Galaxy Tab S10+ and chose our own renderer, because the stroke of Jetpack Ink got thinner when the pen lifted.

## Context

ARCHITECTURE.md planned Jetpack Ink for the stroke under the pen and our own renderer for finished ink. In Ink 1.0.0 the thickness curve of a brush can only be changed through experimental functions. The live stroke would therefore look slightly different from the finished one and change when the pen lifts.

## Decision

`FrontInkView` draws the live stroke with the same outline function as the finished ink, on the same low-latency front buffer that Ink uses (`androidx.graphics`), with the same motion prediction. The pen test contains both, as "Engine A" (ours) and "Engine B" (Jetpack Ink), so that the user decides by writing.

## What the emulator showed (only a hint, not the tablet)

- Drawing the changed area with the graphics chip gave rougher edges than the finished page, visible as a small change when lifting. The changed area is now drawn into small pictures with the same method as the finished page.
- After that, live and finished ink differ only by rounding at the edges, with an average of zero.
- Pen to drawing: 3.6 ms on average, 4.4 ms for 95% of all movements.

## Consequences

- Ink looks the same while writing, afterwards, on Windows and in PDFs.
- We maintain the low-latency code ourselves (one file).
- The library's `clear()` must not be used: after several calls in a row it stops showing new strokes (found in pen test 1). The layer is emptied by drawing on it.
