# Quiz and flashcard files for the notetaking app

This guide is for a chat that writes prompts for the app, or that makes the files itself. It describes version 3.2.0. The examples are checked by an automated test with the same code that imports the real files.

## 1. How it works

1. In the app, the user opens a lecture, presses "Get files for AI" and chooses one of three prompts: **Notes**, **Quiz and flashcards** or **More questions**.
2. The app makes one zip with the lecture's files: slides and AI notes as PDF, the user's own notes as PDF, and the **MD file** of the chosen prompt, if there is one.
3. The app copies a text. The user pastes it into a new chat and adds the zip. For questions, the text has these parts, in this order:
   - the user's short prompt, if there is one
   - "I added a zip file. Open “NAME.md” in it and do exactly what it says. The other files in the zip are the material for it."
   - **a fixed part that the app writes by itself:** rules for the content, the list of files with their keys (see section 6), the format with one example of every type, and for "More questions" the instruction to make only new ones
4. Claude makes **two zips**. The user imports the first under "Quiz" and the second under "Flashcards".

### What this means for the MD file

- The MD file does not have to explain the format, because the fixed part already does. It may repeat it, but it must never say something different.
- The MD file should say what the app cannot know: how many questions, which types and when, how difficult, which topics matter, the language, the style of the explanations, which files count most when they say different things, when to add a picture, and how to check the result.
- The same MD file is used for many lectures. So it must not contain names of lectures, file keys or page numbers. Write "use the keys from the list of files in the message".
- It can be an `.md` or `.txt` file in UTF-8, up to 500 KB.
- Each of the three prompts has its own short text and its own MD file.

## 2. Two files: one for the quiz, one for the flashcards

| | Quiz | Flashcards |
| --- | --- | --- |
| Name of the zip | ends with `Quiz.zip` | ends with `Flashcards.zip` |
| Contains | all types except `card` | only the type `card` |
| Imported under | "Quiz" | "Flashcards" |

Both zips have the same structure inside:

```
Lecture 1 Quiz.zip
├── questions.json
└── img/
    ├── blocks.png
    └── graph.png
```

- The file is called `questions.json` in **both** zips.
- `img` has only the pictures that the items of this zip use. Without pictures, the folder is not needed.
- If the user wants only a quiz or only flashcards, make only that one zip.
- If cards are in the quiz file, the import under "Quiz" leaves them out and says so. The same is true the other way round.

## 3. The structure of questions.json

```json
{
  "format": 1,
  "lecture": "Name of the lecture",
  "items": [
    {
      "id": "q1",
      "type": "single",
      "topic": "Indexes",
      "question": "Which index can be sparse?",
      "options": ["Only one on the sorted column", "Every index", "No index"],
      "correct": [0],
      "explanation": "A sparse index has one entry per block, so the file must be sorted on that column.",
      "sources": [
        { "file": "slides-1", "page": 34, "main": true },
        { "file": "ai-note-1", "page": 5 }
      ]
    }
  ]
}
```

`format` is always the number 1. `lecture` is only for the reader and may be left out. `items` has 1 to 1,000 items.

Fields of every item:

| Field | Needed | Meaning |
| --- | --- | --- |
| `id` | yes | Any short text, such as `q1` or `c1`. It must be different for every item **in this file**. It may start at `q1` again in every new file |
| `type` | yes | One of the seven types in section 4 |
| `topic` | yes | A few words, such as "Indexes". Use exactly the same words for the same topic. The app finds topics that are often answered wrong with it |
| `question` | all except `card` | What is asked |
| `explanation` | all except `card` | Shown after the answer. It says why the answer is right, and why the tempting wrong ones are not. It may only be empty for `open` |
| `sources` | yes | Where it is from, see section 6. An empty list `[]` only together with `onlyInNotes` |
| `onlyInNotes` | no | `true` if it is only in the user's own notes. `sources` is empty then |

## 4. The seven types and when to use them

| `type` | The user | Good for |
| --- | --- | --- |
| `single` | chooses one answer | understanding, comparing, typical mistakes, true or false |
| `multiple` | chooses all right answers | properties, conditions, "which of these are true" |
| `order` | puts steps in order | processes, algorithms, rankings |
| `match` | matches pairs | terms and meanings, parts and their jobs |
| `typed` | types a number or a word | calculations, results, names, abbreviations |
| `open` | writes a text, which an AI grades | explaining why, comparing, describing in own words |
| `card` | turns a card and says how well it went | definitions, formulas, facts to remember |

### single

`options`: 2 to 5 different texts. `correct`: a list with exactly one number. **The first option is 0, not 1.**

```json
{ "format": 1, "items": [
  { "id": "q1", "type": "single", "topic": "Indexes", "question": "Which index can be sparse?", "options": ["Only the one on the sorted column", "Every index", "No index"], "correct": [0], "explanation": "There is one entry per block, so the file must be sorted on that column.", "sources": [{ "file": "slides-1", "page": 34, "main": true }, { "file": "ai-note-1", "page": 5 }] },
  { "id": "q2", "type": "single", "topic": "Indexes", "question": "A secondary index can be sparse.", "options": ["True", "False"], "correct": [1], "fixedOrder": true, "explanation": "The file is not sorted on that column.", "sources": [{ "file": "slides-1", "page": 36, "main": true }, { "file": "ai-note-1", "page": 5 }] }
] }
```

- True or false is a `single` with two options, as in `q2`.
- The app shuffles the options every time. So never write "A and B" or "all of the above". `"fixedOrder": true` keeps the order.

### multiple

`options`: 3 to 6 different texts. `correct`: the numbers of **all** right options, at least one.

```json
{ "format": 1, "items": [
  { "id": "q3", "type": "multiple", "topic": "Column stores", "question": "What is true for a column store?", "options": ["It reads only the columns it needs", "Its values compress well", "It is best for reading one whole row"], "correct": [0, 1], "explanation": "A whole row is spread over all column files.", "sources": [{ "file": "slides-1", "page": 12, "main": true }, { "file": "ai-note-1", "page": 2 }] }
] }
```

It is right only if all right options and no wrong one are chosen.

### order

`steps`: 3 to 8 different texts, **written in the right order**. The app shuffles them.

```json
{ "format": 1, "items": [
  { "id": "q4", "type": "order", "topic": "Memory", "question": "Put these from fastest to slowest.", "steps": ["CPU cache", "Main memory", "SSD"], "explanation": "Further away from the CPU is slower.", "sources": [{ "file": "slides-1", "page": 4, "main": true }, { "file": "ai-note-1", "page": 1 }] }
] }
```

Only one order may be right. The question says where it starts, for example "from fastest to slowest".

### match

`pairs`: 3 to 6 pairs, each `["term", "meaning"]`. No term and no meaning may appear twice.

```json
{ "format": 1, "items": [
  { "id": "q5", "type": "match", "topic": "Terms", "question": "Match each term with its meaning.", "pairs": [["Tombstone", "A record marked as deleted"], ["Sparse index", "One entry per block"], ["Unspanned", "Only whole records in a block"]], "explanation": "A tombstone leaves a hole in the block.", "sources": [{ "file": "slides-1", "page": 21, "main": true }, { "file": "ai-note-1", "page": 3 }] }
] }
```

### typed

Either `number` or `accept`, never both.

```json
{ "format": 1, "items": [
  { "id": "q6", "type": "typed", "topic": "Blocks", "question": "How many records of 40 B fit into a block of 8,192 B?", "number": { "value": 204, "tolerance": 0 }, "explanation": "$\\lfloor 8192 / 40 \\rfloor = 204$", "sources": [{ "file": "slides-1", "page": 18, "main": true }, { "file": "ai-note-1", "page": 3 }] },
  { "id": "q7", "type": "typed", "topic": "Compression", "question": "What is the short name for run-length encoding?", "accept": ["RLE"], "explanation": "It stores a value and how often it repeats.", "sources": [{ "file": "slides-1", "page": 15, "main": true }, { "file": "ai-note-1", "page": 2 }] }
] }
```

- `tolerance` says how far away the answer may be. With `"value": 3.14, "tolerance": 0.01`, everything from 3.13 to 3.15 is right.
- The question says which unit and how many decimals are wanted.
- `accept` has every text that counts as right, also other spellings. Capital letters and spaces around the text do not matter. Use it only for very short answers.

### open

An AI compares the user's text with `points`. It does not see the slides or the pictures, so everything it needs is in the item.

```json
{ "format": 1, "items": [
  { "id": "q8", "type": "open", "topic": "Slotted block", "question": "Why is the free space of a slotted block in the middle?", "answer": "Slots grow from the start and records from the end, so nothing has to be shifted.", "points": [{ "text": "Slots and records grow towards each other", "score": 2 }, { "text": "Nothing has to be shifted", "score": 1 }], "context": "Slotted block: header, slot array, free space, records from the end.", "explanation": "", "sources": [{ "file": "slides-1", "page": 25, "main": true }, { "file": "ai-note-1", "page": 4 }] }
] }
```

- `answer`: a model answer, shown to the user afterwards.
- `points`: what a good answer must say, at least one. `score` is more than 0 and says how important the point is. The app turns the sum into 0 to 10, and 8 counts as right.
- `context`: the facts that are needed for grading. If the question has a picture, describe the picture here in words.

### card

`front` and `back` instead of `question` and `explanation`. Cards go into the second zip.

```json
{ "format": 1, "items": [
  { "id": "c1", "type": "card", "topic": "Blocks", "front": "What is a tombstone?", "back": "A record that is only marked as deleted.", "sources": [], "onlyInNotes": true }
] }
```

One fact per card, and a back that is short enough to remember.

## 5. Texts, pictures and formulas

All texts that the user reads can have these three: questions, options, steps, pairs, explanations, model answers and both sides of a card.

**Text:** Markdown with bold, italic, code, code blocks, lists and tables. No HTML. In JSON, a new line is written as `\n`, a quotation mark as `\"` and a backslash as `\\`.

**Pictures:**

1. Save the picture as PNG or JPG in the folder `img` of the same zip, for example `img/blocks.png`.
2. Put it into the text exactly where it should appear: `![what the picture shows](img/blocks.png)`

```
"question": "Look at the file.\n\n![Three blocks next to each other](img/blocks.png)\n\nWhich index can be sparse?"
```

- Simple names: small letters, numbers and `-`, without spaces or brackets.
- The name in the text and the name in the zip must be the same, also in capital letters.
- The words in the square brackets say what the picture shows. They are needed.
- It works in an option too: `"options": ["![Graph going up](img/up.png)", "![Graph going down](img/down.png)"]`
- A picture in the question must not show the answer. A picture with the solution belongs in the explanation or on the back of a card.
- Pictures are shown on a white card, so dark lines on white are best.
- A picture can be drawn, or cut out of the slides.

**Formulas:** LaTeX, `$x^2$` inside a line and `$$...$$` on its own line. In JSON every backslash is doubled: `$\\frac{a}{b}$`.

## 6. Sources

```
"sources": [
  { "file": "slides-1", "page": 34, "main": true },
  { "file": "ai-note-1", "page": 5 }
]
```

- `file` is a **key**, not the name of the file. The copied message has a list such as `slides-1 = "Name.pdf", pages 1 to 40`. Use exactly these keys. They are different for every lecture.
- A PDF with more than 100 pages comes in parts. Each part has its own key, such as `slides-1` and `slides-1b`, and its pages start at 1 again.
- `page` is the page of the PDF file, starting at 1. It is not the number printed on the slide.
- `"main": true` belongs to the one page that helps most. The app offers that page first.
- Every item should have a page from the slides and one from the AI note. If one of the two really has no such page, give only the other one and keep the question. Never invent a page.
- The user's own notes have no key and are never a source. For something that is only there, use `"sources": []` and `"onlyInNotes": true`.

## 7. More questions later

**Return only the new items. The app adds them to the old ones.** Nothing old has to be copied.

- With the prompt "More questions", the zip also has `existing-questions.json`. It has all questions and cards that exist, also those that the user deleted. It is only there so that Claude does not make the same ones again.
- **Never copy old items into the new files.** The app does not look for duplicates, so the user would get them twice.
- Do not change or correct old items. That is not possible with an import.
- The old items, the answers and the progress stay exactly as they are.
- IDs can start at `q1` and `c1` again.
- It is the same format and again two zips, one for the quiz and one for the flashcards.
- `existing-questions.json` is a simpler list and **not** in the import format. Do not use it as a pattern. Its pictures are only described in words, so do not use them.
- The copied message can name topics that the user often gets wrong. Make more items about those.

## 8. Check before giving the files to the user

If one thing is wrong, the app imports nothing and shows a list of the problems. The user copies that list back into the chat. Then correct everything and give the **whole** zip again.

- [ ] Two zips, and each has its own `questions.json`
- [ ] No `card` in the quiz, and only `card` in the flashcards
- [ ] Valid JSON: no comments, no comma after the last item, all backslashes doubled
- [ ] Every `id` only once per file
- [ ] `correct` counts from 0 and really points to the right option
- [ ] The number of options, steps and pairs is allowed, and none appears twice
- [ ] Every picture that is named is in `img` of the same zip, and is a real PNG or JPG
- [ ] Only keys from the message in `sources`, and only pages that exist
- [ ] At most 1,000 files in a zip, and 300 MB when unpacked
- [ ] Every answer was checked again with the slides
