# 10. How Study stores questions, answers and progress

**Context.** docs/STUDY.md adds quizzes, flashcards and a queue per subject. Everything has to work offline on both devices, be combined without losing an answer, and be calculated again from the list of answers. The other device can still have an older version.

**Decision.**

- **The same log and the same sync.** Study has its own kinds of operations (`StudyChange`, numbers 9, 14 to 19, 27 and 30 to 37). Older versions keep them without understanding them (decision 9), and after an update they are applied.
- **What belongs to a folder or lecture is stored there:** the subject mark, the limit, the two new prompts, the place in the queue, resets, and which key stood for which PDF. So moving, the bin and deleting for good work without extra rules.
- **Questions and answers have tables of their own** (format 2 of the database). An operation about them names its lecture in `Op.note`, so deleting the lecture for good also removes them. A question that is deleted for good never comes back because of an answer from the other device, and an answer alone does not bring back a lecture. New questions do.
- **Numbers are never stored.** `StudyBook` calculates everything from the answers. 3,000 items with 30,000 answers take about 80 ms on the laptop.
- **Today's percentage** counts groups: what was there when the day began, and everything that joined later as "extra". A random test with 3,000 days checks that it never goes down. A reset is meant to begin again at 0 (since 3.2.1). Two exceptions remain: changes from the other device, and deleting a question for good on the day it was answered.
- **Pictures** are stored under the hash of their content like all files, and every question remembers which name stood for which file.

**Consequences.** Version 0.15.3 cannot open the new database format. The copy that is made before the change brings it back. Version 0.15.3 also removes files from OneDrive that it does not know, which includes pictures of questions. The device that has them sends them again, but both devices should be updated before the first import.
