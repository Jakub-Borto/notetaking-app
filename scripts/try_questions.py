"""Questions in the tablet app, as the user adds them: a lecture with PDFs, importing the zip of the test subject, reading a question with a picture and
one with a formula. Needs a running emulator and assembleFast (the app as it is released, without unused code)."""
from droid import *
P = "app.notetaking.personal.dev"; d = Droid(P, "app.notetaking.android.MainActivity", sys.argv[1] if len(sys.argv) > 1 else None); T = os.path.join(ROOT, "testdata/study/test-subject")
d.sh(f"pm clear {P}"); print(d.install("app/android/build/outputs/apk/fast/android-fast.apk"))
FILES = {"Slides1.pdf": "Lecture 1 Addition - Slides.pdf", "Note1.pdf": "Lecture 1 Addition - AI note.pdf", "Quiz1.zip": "Lecture 1 Addition - Quiz.zip", "Cards1.zip": "Lecture 1 Addition - Flashcards.zip", "Broken.zip": "../broken.zip"}
for to, name in FILES.items(): d.adb("push", os.path.join(T, name), f"/sdcard/Download/{to}"); d.sh(f"am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/{to}")
def pick(name):
    time.sleep(2)
    if not any(name in t for t in d.texts()): d.tap("Show roots", wait=1); d.tap("Downloads", wait=1.5)
    d.tap(name, wait=2.5)
def expect(text):
    for _ in range(12):
        if any(text in t for t in d.texts()): return print("ok:", text)
        time.sleep(.5)
    d.shot("q-missing"); raise SystemExit(f"'{text}' is not on the screen. There is: {d.texts()}\n{d.crashes()}")
d.first(3); d.tap("New", wait=.6); d.tap("Lecture", wait=.8); d.type("Lecture 1"); d.tap("Create lecture", wait=1.5)
if "Got it" in d.texts(): d.tap("Got it")
d.tap("PDF", nth=0, wait=1); d.tap("Choose a PDF", wait=0); pick("Slides1.pdf"); expect("5 slides"); d.tap("PDF", nth=1, wait=0); pick("Note1.pdf"); expect("2 pages")
# "Import" 0 is for recordings, 1 for the quiz, 2 for the flashcards.
d.tap("Import", wait=0, nth=1); pick("Broken.zip"); expect("This file can’t be imported"); d.shot("q-broken"); d.tap("Close", wait=1)
d.tap("Import", wait=0, nth=1); pick("Cards1.zip"); expect("There are no questions in this file"); d.tap("OK", wait=1); d.tap("Import", wait=0, nth=2); pick("Cards1.zip"); expect("5 flashcards are ready"); d.tap("Add 5 flashcards", wait=.5); expect("5 flashcards added"); time.sleep(6)
d.tap("Import", wait=0, nth=1); pick("Quiz1.zip"); expect("11 questions are ready"); assert not any("can’t be drawn" in t for t in d.texts()); d.shot("q-import"); d.tap("Add 11 questions", wait=.5); expect("11 questions added"); time.sleep(6); d.shot("q-lecture")
if "More for the quiz" not in d.texts(): d.swipe(1400, 1500, 1400, 400)
d.tap("More for the quiz", wait=.6); d.tap("Show all questions", wait=1.5); d.tap("What is the result?", wait=1.5, nth=0); expect("Right answer: 6"); d.shot("q-formula"); d.swipe(1400, 1250, 1400, 500, wait=1); d.tap("Which number is missing?", wait=2, nth=0); d.shot("q-picture")
print("crashes:", d.crashes()); print("OK")
