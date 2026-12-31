"""Study with both real apps and a pretended OneDrive and Haiku: import on the tablet, study there and on the laptop, compare the numbers, and grade an
open answer without and with internet. Needs an emulator and gradlew :app:android:assembleFast. It starts and stops everything else itself."""
from droid import *
from laptop import Laptop
import shutil
PORT = 8787; HAIKU = 8788; P = "app.notetaking.personal.dev"; ID = "11111111-2222-3333-4444-555555555555"; T = os.path.join(ROOT, "testdata/study/test-subject"); DATA = os.path.join(ROOT, "app/desktop/build/drive-data")
bad = []; d = Droid(P, "app.notetaking.android.MainActivity")
def check(what, ok): print(("ok   " if ok else "BAD  ") + what, flush=True); ok or bad.append(what); return ok
def java(what):
    o = subprocess.run(["powershell", "-NoProfile", "-Command", f"(Get-CimInstance Win32_Process -Filter \"name='java.exe'\" | Where-Object {{ $_.CommandLine -match '{what}' }}).ProcessId"], capture_output=True, text=True).stdout.split(); return o
def kill(what):
    for p in java(what): subprocess.run(["taskkill", "/F", "/PID", p], capture_output=True)
def run(*a): subprocess.Popen(["bash", os.path.join(ROOT, "gradlew"), "-q", *a], cwd=ROOT, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
def open_port(p, s=60):
    import socket; end = time.time() + s
    while time.time() < end:
        try: socket.create_connection(("127.0.0.1", p), 1).close(); return
        except OSError: time.sleep(.3)
    raise SystemExit(f"Nothing answers on port {p}")
def wait_for(f, s=20):
    end = time.time() + s
    while time.time() < end:
        try:
            if f(): return True
        except AssertionError: pass
        time.sleep(.4)
    return False
def has(text, s=15): return wait_for(lambda: any(text in t for t in d.texts()), s) or print("     there is:", d.texts()) or False
def has_l(text, s=15): return wait_for(lambda: any(text in t for t in l.names()), s) or print("     there is:", l.names()) or False
def pick(name):
    time.sleep(2)
    if not any(name in t for t in d.texts()): d.tap("Show roots", wait=1); d.tap("Downloads", wait=1.5)
    d.tap(name, wait=2.5)
def go_home():
    for _ in range(4):
        if "Folders" in d.texts() and "Recent" in d.texts() or "For today" in d.texts(): break
        d.tap("Home", wait=.8); break

def prepare():
    global l
    for w in ("FakeCloud", "FakeHaikuMain", "desktop.Driver"): kill(w)
    # Windows lets go of the files a moment after the programs are gone. What stays from an earlier run would count as real notes.
    for folder in (DATA, os.path.join(ROOT, "data/onedrive/build/fake-cloud")):
        assert wait_for(lambda: shutil.rmtree(folder, ignore_errors=True) or not os.path.exists(folder), 20), f"{folder} could not be deleted"
    run(":data:onedrive:fakeCloud"); open_port(PORT); run(":data:grading:fakeHaiku"); open_port(HAIKU)

    # ---- the tablet: connect, a lecture with its files and questions, a subject
    print(d.install("app/android/build/outputs/apk/fast/android-fast.apk")); d.sh(f"pm clear {P}"); d.adb("root"); time.sleep(1.5)
    for p in (PORT, HAIKU): d.adb("reverse", f"tcp:{p}", f"tcp:{p}")
    uid = d.sh(f"stat -c %u /data/data/{P}").strip().splitlines()[-1]; F = f"/data/data/{P}/files"
    d.sh(f"mkdir -p {F}", f"echo http://127.0.0.1:{PORT} > {F}/fake-cloud.txt", f"echo http://127.0.0.1:{HAIKU} > {F}/fake-haiku.txt", f"chown -R {uid}:{uid} {F}", f"restorecon -R {F}")
    FILES = {"Slides1.pdf": "Lecture 1 Addition - Slides.pdf", "Note1.pdf": "Lecture 1 Addition - AI note.pdf", "Quiz1.zip": "Lecture 1 Addition - Quiz.zip", "Cards1.zip": "Lecture 1 Addition - Flashcards.zip"}
    for to, name in FILES.items(): d.adb("push", os.path.join(T, name), f"/sdcard/Download/{to}"); d.sh(f"am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/{to}")
    d.start(3); d.tap("Connect OneDrive", wait=1); d.type(ID); d.tap("Save", wait=3)
    d.tap("New", wait=.6); d.tap("Folder", wait=.8); d.type("Math"); d.tap("Create folder", wait=1.5)
    if "Mark as subject" not in d.texts(): d.tap("Math", wait=1)
    d.tap("Mark as subject", wait=1); check("the folder is a subject", has("This folder is a subject")); d.tap("New", wait=.6); d.tap("Lecture", wait=.8); d.type("Lecture 1"); d.tap("Create lecture", wait=1.5)
    if "Got it" in d.texts(): d.tap("Got it")
    d.tap("PDF", nth=0, wait=1); d.tap("Choose a PDF", wait=0); pick("Slides1.pdf"); has("5 slides"); d.tap("PDF", nth=1, wait=0); pick("Note1.pdf"); has("2 pages")
    d.tap("Import", wait=0, nth=1); pick("Quiz1.zip"); has("11 questions are ready"); d.tap("Add 11 questions", wait=7); d.tap("Import", wait=0, nth=2); pick("Cards1.zip"); has("5 flashcards are ready"); d.tap("Add 5 flashcards", wait=1); d.tap("Add to Study", wait=1); check("the lecture is in the queue", has("1st in the Math queue")); d.shot("study-1")
    d.tap("Sync lecture", wait=1); check("the tablet is up to date", has("Up to date", 30))

    # ---- the laptop: gets everything, does the flashcards
    run(":app:desktop:drive", f"-Pfake=http://127.0.0.1:{PORT}", f"-Phaiku=http://127.0.0.1:{HAIKU}"); l = Laptop(); time.sleep(3)
    if "Use it offline" in l.names(): l.tap("Use it offline", 1)
    if not has_l("1 quiz and 1 flashcard deck for today", 3): l.tap("Sync all", 1)
    check("the laptop shows Study on Home", has_l("1 quiz and 1 flashcard deck for today", 40)); l.shot("study-l1"); l.tap("Open", 1); check("the numbers on the laptop", has_l("0 of 16"))
    l.do("tap start-Math-Cards") if "start-Math-Cards" in l.names() else l.tap("Open Math", 1) or l.tap("Start flashcards", 1.5); has_l("0 of 5 done"); l.shot("study-l2")
    for i in range(5): l.tap("Show answer", .5); l.tap("3 Knew it", .6)
    check("the cards are done", has_l("Flashcards done", 6)); l.shot("study-l3")
    if "Close" in l.names(): l.tap("Close", .6)
    l.tap("Sync all", 1); check("the laptop is up to date", has_l("Up to date", 30))

    # ---- the tablet: sees the answers of the laptop, and does the quiz
    d.tap("Home", wait=1); d.tap("Sync all", wait=2); check("the tablet knows what the laptop did", has("1 quiz for today", 30)); d.shot("study-2"); d.tap("Open", wait=1.5); check("known on the tablet: 5 of 16", has("31%")); check("work on the tablet", has("5 of 16")); d.shot("study-3")
    d.tap("Settings", wait=1); d.tap("Edit", wait=1, nth=0); b = [n for n in d.tree() if "EditText" in (n.get("class") or "")][-1]; x0, y0, x1, y1 = d.bounds(b); d.tap_at((x0 + x1) // 2, (y0 + y1) // 2); d.type("invented-key-for-tests-0a1b"); d.key(4)
    if "Keys and IDs" in d.texts() and "Test key" not in d.texts(): d.tap("Edit", wait=1, nth=0)
    d.tap("Test key", wait=2); check("the pretended key works", has("The key works.")); d.shot("study-4"); d.tap("Done", wait=1)
    return l
l = Laptop() if "quiz" in sys.argv else prepare()  # "quiz": go on after a run that stopped there
kill("FakeHaikuMain"); d.tap("Home", wait=1); d.tap("Open", wait=1.5); d.tap("Continue Math", wait=2)
def press(name, **k): d.tap(name, wait=.5, **k)
def field(): b = d.bounds([n for n in d.tree() if "EditText" in (n.get("class") or "")][-1]); d.tap_at((b[0] + b[2]) // 2, (b[1] + b[3]) // 2, .8)
def no_keyboard():
    if "mInputShown=true" in d.sh("dumpsys input_method | grep mInputShown"): d.key(4); time.sleep(.5)
later = graded = False
for i in range(30):
    t = d.texts()
    if not any(x.startswith("Question ") for x in t): break
    if any(x.startswith("Open question") for x in t):
        field(); d.type("Because the same dots are counted"); no_keyboard()
        if "Check answer" not in d.texts(): print("     there is:", d.texts()); d.shot("study-open")
        press("Check answer")
        if not later: later = check("without internet the answer is saved", has("Saved. It will be graded", 40)); d.shot("study-5"); press("Next"); continue
    elif any(x.startswith("Match pairs") for x in t):
        y = [d.bounds(x) for x in d.tree() if x.get("clickable") == "true" and 250 < d.bounds(x)[1] < 1400]; left = sorted({b for b in y if b[0] < 1300 and b[2] < 1450}, key=lambda b: b[1]); right = sorted({b for b in y if b[0] > 1300}, key=lambda b: b[1])
        for a, b in zip(left, right): d.tap_at((a[0] + a[2]) // 2, (a[1] + a[3]) // 2, .3); d.tap_at((b[0] + b[2]) // 2, (b[1] + b[3]) // 2, .3)
        press("Check answer")
    elif any(x.startswith("Put in order") for x in t): press("Check answer")
    elif any(x.startswith("Type") for x in t): field(); d.type("7"); no_keyboard(); press("Check answer")
    else:
        y = sorted([d.bounds(x) for x in d.tree() if x.get("clickable") == "true" and d.bounds(x)[2] - d.bounds(x)[0] > 900], key=lambda b: b[1]); b = y[0]; d.tap_at(b[2] - 60, (b[1] + b[3]) // 2, .4); press("Check answer")
    t = d.texts(); end = [x for x in ("Next", "Finish") if x in t]
    if not end: print("     there is:", t); d.shot("study-stuck"); check("the quiz goes on", False); break
    press(end[0])
    if later and i > 5: break
if "Close the quiz" in d.texts(): d.tap("Close the quiz", wait=1)
elif "Close" in d.texts(): d.tap("Close", wait=1)
check("there was an open question without internet", later); d.tap("Home", wait=1); d.tap("Open", wait=1.5); check("it waits for its grade", has("waits for a grade")); d.shot("study-6")
run(":data:grading:fakeHaiku"); open_port(HAIKU); d.sh("input keyevent 3"); time.sleep(1); d.start(2, fresh=False); check("it was graded when Haiku was there again", has("1 answer was graded", 40)); d.shot("study-7"); d.tap("Show", wait=1.5); check("with points", has("of 10")); d.shot("study-8"); d.tap("Done", wait=1)

# ---- both show the same numbers in the end
d.tap("Sync all", wait=2); has("Up to date", 30); l.tap("Sync all", 2); has_l("Up to date", 30); d.tap("Sync all", wait=2); has("Up to date", 30); d.shot("study-9"); l.shot("study-l4")
def numbers(all): return sorted({re.sub(r"\s+", " ", t) for t in all if re.search(r"^\d+%$|^\d+ of \d+$|^was \d+%$", t)})
a = numbers(d.texts()); b = numbers(l.names()); print("     tablet:", a, "\n     laptop:", b); check("the same numbers on both", bool(a) and set(a) == set(b))
print("crashes:", d.crashes())
for w in ("FakeCloud", "FakeHaikuMain", "desktop.Driver"): kill(w)
print("OK" if not bad else f"{len(bad)} BAD: {bad}")
