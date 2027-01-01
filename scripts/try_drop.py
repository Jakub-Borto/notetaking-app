"""Dragging files into a lecture on the laptop, through the part of the window that Windows talks to (DROP-1 to DROP-3). The real mouse is not used.
Before: an empty app/desktop/build/drive-data, and gradlew :app:desktop:drive."""
import os, time
from laptop import Laptop
T = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "testdata", "study", "test-subject")); f = lambda e: os.path.join(T, "Lecture 1 Addition - " + e); bad = []
SOUND = os.path.join(T, "..", "..", "..", "build", "drop try.wav")
import wave
with wave.open(SOUND, "wb") as w: w.setnchannels(1); w.setsampwidth(2); w.setframerate(8000); w.writeframes(b"\0\0" * 8000)
def check(what, ok): print(("ok   " if ok else "BAD  ") + what, flush=True); ok or bad.append(what)
l = Laptop(); time.sleep(4); l.do("size 1500 1000"); has = lambda t: any(t in n for n in l.names())
def until(t, s=15):
    end = time.time() + s
    while time.time() < end:
        if has(t): return True
        time.sleep(.3)
    return False
if "Use it offline" in l.names(): l.tap("Use it offline", 1)
if "Drop folder" not in l.names(): l.tap("New folder", 1); l.do("type Drop folder"); l.tap("Create folder", 1.5)
if "New lecture" not in l.names(): l.tap("Drop folder", 1.5)
l.tap("New lecture", 1)
l.do("type Lecture 1"); l.tap("Create lecture", 1.5); ("Got it" in l.names()) and l.tap("Got it", .5)
# The middle of each box in a window of 1500 x 1000. The two boxes at the bottom are lower after two recordings were added.
AT = {"Slides": (1170, 300), "Recordings": (590, 430), "AI notes": (1170, 430), "Quiz": (590, 612), "Flashcards": (1170, 612), "beside": (700, 110)}
def files(what, place, *names): l.do(f"files {what} {AT[place][0]} {AT[place][1]} " + "|".join(names))
files("enter", "beside", f("Slides.pdf")); files("move", "beside"); l.shot("drop1"); files("move", "Slides"); files("move", "Slides"); l.shot("drop2"); files("drop", "Slides"); check("it asks first", until("Add to Slides")); l.shot("drop-ask"); l.tap("Add to Slides", .5); check("a PDF in Slides", until("1 file added to Slides"))
files("enter", "AI notes", f("AI note.pdf")); files("move", "AI notes"); files("drop", "AI notes"); check("it asks first", until("Add to AI notes")); l.shot("drop-ask"); l.tap("Add to AI notes", .5); check("one in AI notes", until("1 file added to AI notes"))
files("enter", "beside", SOUND, SOUND); files("move", "Recordings"); l.shot("drop3"); files("drop", "Recordings"); check("it asks first", until("Add to Recordings")); l.shot("drop-ask"); l.tap("Add to Recordings", .5); check("two recordings at once", until("2 files added to Recordings"))
files("enter", "Slides", SOUND); files("move", "Slides"); files("drop", "Slides"); check("a recording on Slides is not taken", until("Nothing was added."))
files("enter", "beside", f("Quiz.zip")); files("move", "Quiz"); l.shot("drop4"); files("leave", "Quiz"); time.sleep(.3); l.shot("drop5"); files("enter", "Quiz", f("Quiz.zip"), f("More quiz.zip")); files("move", "Quiz"); files("drop", "Quiz")
check("the quiz is checked", until("11 questions are ready")); l.tap("Add 11 questions", 1); check("then the next one", until("3 questions are ready")); l.tap("Add 3 questions", 1)
files("enter", "Flashcards", f("Flashcards.zip")); files("move", "Flashcards"); files("drop", "Flashcards"); check("the flashcards", until("5 flashcards are ready")); l.tap("Add 5 flashcards", 1.5); l.shot("drop6"); print(l.names()[-34:])
os.remove(SOUND); print("BAD: " + "; ".join(bad) if bad else "Everything works.")
