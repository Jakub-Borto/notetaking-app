# Format of "Export everything"

A zip with the same folders as in the app.

| In the zip | From |
| --- | --- |
| `<name>/` | a folder or lecture |
| `<name>/Prompt.txt` | its own prompt |
| `<note>.pdf` | the note as a PDF, with vector ink and selectable text |
| `<note>.json` | the same note as data, see below |
| `<note>.txt` | all typed text of the note, when there is any |
| `<note> images/` | the original images |
| `*.pdf`, `*.m4a` … | slides and recordings, byte for byte as they were imported or recorded |
| `<title>.md` | AI notes |
| `<lecture>/Quiz/`, `<lecture>/Flashcards/` | `questions.json` with the questions, or with the flashcards, and `img/` with their pictures. The format is the one the app imports. `files` says which PDF each name of a source means |
| `Study answers.html` | all your answers as a table, for every browser |

Things in the bin are in the folder `Bin`.

## Notes as JSON

All positions are in 1/100 mm. `area` is the part of the content that the page shows; positions do not change when a page is resized.

```json
{
  "format": "notetaking-app-note", "version": 1, "unit": "1/100 mm", "name": "Eigenvalues",
  "pages": [{
    "type": "slide",
    "area": {"left": -3100, "top": -600, "right": 17400, "bottom": 20700},
    "slide": {"file": "Lecture 3.pdf", "page": 12, "width": 14300, "height": 8044},
    "objects": [
      {"kind": "ink", "color": "#1b2233", "writtenAt": 1798340000000, "lines": [[100, 200, 45, 110, 205, 46]]},
      {"kind": "shape", "shape": "triangle", "color": "#d0342c", "lines": [[0, 0, 40, 1000, 0, 40]]},
      {"kind": "image", "file": "a1b2c3.png", "corners": [[0, 0], [3000, 0], [3000, 2000], [0, 2000]]},
      {"kind": "text", "versions": ["Typed text"], "letterHeight": 430, "corners": [[0, 0], [6000, 0], [6000, 900], [0, 900]]}
    ]
  }]
}
```

- `lines`: every line is one list with x, y and thickness of each point. To draw ink, use a curve through the middles between neighbouring points (see [ink-format.md](ink-format.md)). Shapes have straight lines.
- `writtenAt`: milliseconds since 1970.
- `corners`: top left, top right, bottom right, bottom left, after moving and rotating.
- `versions` has more than one text when both devices changed the same text box and the user has not chosen yet.
- Types of pages: `a4`, `endless`, `custom`, `slide`, `whiteboard`. The area of a whiteboard is the part that has something on it.
