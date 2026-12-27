"""Version 0.11 with both real apps: AI notes as PDFs, the viewer, PDF pages in a note, the plus button of endless pages, deleting permanently.
Before: an emulator, gradlew :app:android:assembleFast, gradlew :data:onedrive:fakeCloud, and gradlew :app:desktop:drive -Pfake=http://127.0.0.1:8787 with an empty app/desktop/build/drive-data.
`try_pdfs.py laptop` goes on after the tablet part."""
from droid import *
from laptop import Laptop
P = "app.notetaking.personal.dev"; ID = "11111111-2222-3333-4444-555555555555"; bad = []
def check(what, ok): print(("ok   " if ok else "BAD  ") + what, flush=True); ok or bad.append(what)
def wait_for(f, s=25):
    end = time.time() + s
    while time.time() < end:
        try:
            if f(): return True
        except AssertionError: pass
        time.sleep(.4)
    return False
def sees(t, s=10): return wait_for(lambda: any(t in x for x in d.texts()), s)
def row(t): return next(x for x in l.names() if x.startswith(t))
def pick(): time.sleep(2); (any("Sample.pdf" in t for t in d.texts()) or d.shot("p-picker")); d.tap("Sample.pdf", exact=False, wait=2)
l = Laptop(); l.do("size 1400 1000")
if "Connect OneDrive" in l.names(): l.tap("Connect OneDrive", 1)
if "Save" in l.names(): l.do("type " + ID); l.tap("Save", 3)
d = Droid(P, "app.notetaking.android.MainActivity")
if "laptop" not in sys.argv:
    print(d.install("app/android/build/outputs/apk/fast/android-fast.apk")); d.sh(f"pm clear {P}"); d.adb("root"); time.sleep(1.5); d.adb("reverse", "tcp:8787", "tcp:8787")
    uid = d.sh(f"stat -c %u /data/data/{P}").strip().splitlines()[-1]; d.sh(f"mkdir -p /data/data/{P}/files", f"echo http://127.0.0.1:8787 > /data/data/{P}/files/fake-cloud.txt", f"chown -R {uid}:{uid} /data/data/{P}/files", f"restorecon -R /data/data/{P}/files")
    d.adb("push", os.path.join(ROOT, "build/sample.pdf"), "/sdcard/Download/Sample.pdf"); d.sh("am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/Sample.pdf")
    d.start(2.5); d.tap("Connect OneDrive", wait=1); d.type(ID); d.tap("Save", wait=3)
    d.tap("New"); d.tap("Lecture"); d.type("Lecture 3"); d.tap("Create lecture", wait=1.5); d.tap("Add PDF"); pick(); check("AI notes are listed", sees("Sample")); d.shot("p1")
    d.tap("Sample", exact=False, wait=2); check("the PDF opens in a tab", sees("Page 1 of")); d.tap("Larger"); d.tap("Larger", wait=1); check("zoomed", "156%" in d.texts()); d.swipe(1400, 1300, 1400, 500, wait=1.5); d.shot("p2"); d.tap("Fit to the width")
    d.key("BACK"); time.sleep(1); d.tap("Note"); d.type("Exercise"); d.tap("Endless A4"); d.tap("Create note", wait=2)
    # The lower edge of the endless page, and the plus button.
    for _ in range(3): d.swipe(1400, 1400, 1400, 400, wait=1)
    d.shot("p3"); check("the plus button", "Make this page longer" in d.texts()); b = d.find("Make this page longer"); check(f"wide but low: {b}", b[2] - b[0] > 6 * (b[3] - b[1])); d.tap("Make this page longer", wait=1); d.shot("p4"); check("the page went on", "Make this page longer" not in d.texts())
    d.tap("Show all pages", wait=1); d.tap("Page", wait=1); d.shot("p5"); d.tap("Import a PDF as pages"); pick(); check("the question", sees("Fit to the other pages")); d.shot("p6"); n = next(t for t in d.texts() if re.fullmatch(r"Add \d+ pages?", t)); d.tap(n, wait=3); d.tap("Show all pages", wait=1)
    VirtualPen(d).line(loops(900, 700), .35).away().run(); time.sleep(1); d.shot("p7"); d.tap("Sync note", wait=3)
# The same on the laptop.
l.tap("Home", 1); l.tap("Sync all", 1); check("the lecture is on the laptop", wait_for(lambda: any("Lecture 3" in x for x in l.names()))); l.tap("Lecture 3", 1.5); l.shot("q1"); l.tap(row("Sample"), 2); check("the PDF opens on the laptop", wait_for(lambda: any("Page 1 of" in x for x in l.names()))); l.do("wheel 600 400 4"); time.sleep(1.5); l.shot("q2"); l.do("wheel 600 400 -4 ctrl"); time.sleep(1.5); l.shot("q3")
l.tap("Open another note", 1); l.tap(row("Exercise"), 3); l.shot("q4"); l.tap("Show all pages", 1.5); l.shot("q5")
# Deleted permanently on the laptop, gone on the tablet.
l.tap("Home", 1); l.tap("Lecture 3", 1); l.tap("More for Sample", .6); l.tap("Move to bin", .8); l.tap("Move to bin", 1.5); l.tap(row("Bin"), 1); l.shot("q6"); l.tap("Delete permanently", .8); l.shot("q7"); l.tap("Delete permanently", 1.5); check("the bin is empty", "The bin is empty." in l.names()); l.tap("Sync all", 3)
d.key("BACK"); time.sleep(1); d.tap("Sync lecture", wait=4); check("gone on the tablet too", wait_for(lambda: not any(t.startswith("Sample") for t in d.texts()), 12)); d.shot("p8"); d.tap("Bin", wait=1.5) if "Bin" in d.texts() else None; check("and not in its bin", "The bin is empty." in d.texts()); d.shot("p9")
check("no crashes", not d.crashes()); print("BAD: " + "; ".join(bad) if bad else "Everything works.")
