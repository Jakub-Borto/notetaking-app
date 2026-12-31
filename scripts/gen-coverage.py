"""Writes docs/test-coverage.md: which tests cover which requirement of the SPEC. Fails when one has neither a test nor a reason."""
import glob, os, re, sys
ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..")); os.chdir(ROOT)
spec = []
for l in open("docs/SPEC.md", encoding="utf8"):
    m = re.match(r"- \*\*([A-Z]+\d*-\d+)\*\* (.*)", l)
    if m: spec.append((m[1], re.sub(r"[*`]", "", m[2])))
study = []
for l in open("docs/STUDY.md", encoding="utf8"):
    m = re.match(r"\*\*([A-Z]+\d*-\d+)\*\* (.*)", l)
    # How to work together and what to ask are not things that the app does.
    if m and m[1].split("-")[0] not in ("ASK", "START"): study.append((m[1], re.sub(r"[*`]", "", m[2])))
tests = {}
for f in sorted(glob.glob("*/**/*.kt", recursive=True)):
    if "Test" not in f or os.sep + "build" + os.sep in f: continue
    for n in re.findall(r"@Test fun `([^`]*)`", open(f, encoding="utf8").read()):
        for i in re.findall(r"\b[A-Z]+\d*-\d+\b", n): tests.setdefault(i, []).append((os.path.basename(f)[:-3], re.sub(r"^([A-Z]+\d*-\d+ )+", "", n)))
# What only a person or a device can check. It is also in HUMAN_TODO.md or was done by hand with the script named here.
HAND = {
    "INK-1": "Smoothness on the 120 Hz screen: the user, pen tests 1 to 4 on the tablet",
    "INK-5": "S Pen button: the user, pen test 3, and `scripts/try_pen_button.py`",
    "INK-6": "Pen, fingers and palm: the user, pen tests 1 to 4, and `scripts/try_writing.py`",
    "NAV-12": "Labels under a hovering S Pen: `scripts/try_menus.py`",
    "QS-1": "Finding each other in a real Wi-Fi: HUMAN_TODO.md",
    "QS-8": "University Wi-Fi: HUMAN_TODO.md",
    "REC-1": "`scripts/try_player.py` checks that the installed app has no permission for the microphone",
    "SYNC-1": "The real OneDrive: HUMAN_TODO.md", "SET-2": "The real sign-in: HUMAN_TODO.md",
    "INST-3": "Installing on the tablet: HUMAN_TODO.md", "INST-4": "The first release on GitHub: HUMAN_TODO.md", "INST-6": "`scripts/try_update.py` and `scripts/try_update_tablet.py`",
    "PERF-1": "Measured with `scripts/measure_tablet.py`, see docs/performance.md. The real tablet: HUMAN_TODO.md",
    "PIC-2": "The import accepts PNG and JPG only: QuestionFileTest, broken.zip", "PIC-5": "A rule for Claude, in the prompt (QuizPrompt)", "PIC-11": "Files are stored by their hash already",
    "MATH-4": "Not needed: a library was found, docs/decisions/0011-formulas.md", "MATH-6": "The own drawing is gone. The text notes stay until the user has looked on the tablet: HUMAN_TODO.md",
    "DATA-2": "The tables in Notes.sq, docs/decisions/0010-study-data.md", "DATA-10": "`scripts/secret-scan.sh` before every commit, and the test files are invented", "DATA-11": "Read by hand on 2026-12-31",
    "TEST-5": "The files are in testdata/study/test-subject: HUMAN_TODO.md",
}
out = ["# Which tests cover which requirement", "", "Made by `python scripts/gen-coverage.py`. Do not edit by hand.", ""]; bad = []
def table(all):
    global out
    part = None
    for i, text in all:
        if i.split("-")[0] != part: part = i.split("-")[0]; out += ["", f"## {part}", "", "| Requirement | Tests |", "| --- | --- |"]
        t = tests.get(i, []); cells = [f"{f}: {n}" for f, n in t] + ([f"By hand: {HAND[i]}"] if i in HAND else [])
        if not cells: bad.append(i); cells = ["**nothing**"]
        short = text if len(text) < 90 else text[:87].rsplit(" ", 1)[0] + " …"
        out.append(f"| {i} {short} | {'<br>'.join(c.replace('|', '/') for c in cells)} |".replace("  ", " "))
table(spec); out += ["", "# Study (docs/STUDY.md)"]; table(study); spec += study
open("docs/test-coverage.md", "w", encoding="utf8", newline="\n").write("\n".join(out) + "\n")
print(f"{len(spec)} requirements, {sum(1 for i, _ in spec if i in tests)} with automated tests, {len(bad)} without anything: {' '.join(bad)}"); sys.exit(1 if bad else 0)
