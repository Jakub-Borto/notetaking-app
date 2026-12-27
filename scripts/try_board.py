"""Whiteboards, the order of folders and Back with both real apps, with an older version on the laptop first.
Before: an emulator, gradlew :app:android:assembleFast, gradlew :data:onedrive:fakeCloud (emptied), and gradlew :app:desktop:drive -Pfake=http://127.0.0.1:8787.
`try_board.py tablet` makes everything on the tablet, `try_board.py old` looks at it with version 0.11.0 on the laptop, `try_board.py new` with this version and the same data."""
from droid import *
from laptop import Laptop
P = "app.notetaking.personal.dev"; ID = "11111111-2222-3333-4444-555555555555"; bad = []; part = sys.argv[1]
def check(what, ok): print(("ok   " if ok else "BAD  ") + what, flush=True); ok or bad.append(what)
def wait_for(f, s=20):
    end = time.time() + s
    while time.time() < end:
        try:
            if f(): return True
        except AssertionError: pass
        time.sleep(.4)
    return False
if part == "tablet":
    d = Droid(P, "app.notetaking.android.MainActivity"); print(d.install("app/android/build/outputs/apk/fast/android-fast.apk")); d.sh(f"pm clear {P}"); d.adb("root"); time.sleep(1.5); d.adb("reverse", "tcp:8787", "tcp:8787")
    uid = d.sh(f"stat -c %u /data/data/{P}").strip().splitlines()[-1]; d.sh(f"mkdir -p /data/data/{P}/files", f"echo http://127.0.0.1:8787 > /data/data/{P}/files/fake-cloud.txt", f"chown -R {uid}:{uid} /data/data/{P}/files", f"restorecon -R /data/data/{P}/files")
    d.start(2.5); d.tap("Connect OneDrive", wait=1); d.type(ID); d.tap("Save", wait=3)
    for n in ("Algebra", "Biology", "Chemistry"): d.tap("New"); d.tap("Folder"); d.type(n); d.tap("Create folder", wait=.8)
    # Held, then dragged with the finger to the upper edge of the first folder.
    x, y = d.center("Chemistry"); b = d.find("Algebra"); row = lambda n: (d.find(n)[1] + d.find(n)[3]) // 2; step = row("Biology") - row("Algebra"); top = row("Algebra") - step // 2 + 8
    d.sh(f"input touchscreen motionevent DOWN {x} {y}", "sleep 0.8", *[f"input touchscreen motionevent MOVE {x + 5} {y + (top - y) * i // 6}" for i in range(1, 7)]); d.shot("b1"); d.sh(f"input touchscreen motionevent UP {x + 5} {top}"); time.sleep(1); d.shot("b2")
    check("Chemistry is first now", row("Chemistry") < row("Algebra") < row("Biology"))
    d.tap("Biology", wait=1); d.tap("New"); d.tap("Whiteboard"); d.type("Ideas"); d.tap("Create whiteboard", wait=2); d.shot("b3")
    VirtualPen(d).line(loops(1000, 800), .35).away().run(); time.sleep(.6)
    for _ in range(3): d.swipe(600, 500, 2200, 1300, wait=.9)
    VirtualPen(d).line(loops(1000, 800, r=110), .35).away().run(); time.sleep(.6); d.shot("b4"); check("written twice", "Undo" in d.texts()); d.tap("Show everything", wait=1.5); d.shot("b5")
    d.tap("Sync note", wait=3); d.key("BACK"); time.sleep(1); check("Back goes to the folder", any("Ideas" in t for t in d.texts()) and "Show everything" not in d.texts()); d.key("BACK"); time.sleep(1); check("and then to Home", "Recent" in d.texts()); d.shot("b6"); check("no crash", not d.crashes())
else:
    l = Laptop(); time.sleep(1); l.do("size 1400 1000")
    if "Connect OneDrive" in l.names(): l.tap("Connect OneDrive", 1)
    if "Save" in l.names(): l.do("type " + ID); l.tap("Save", 3)
    if "Home" in l.names(): l.tap("Home", 1)
    l.tap("Sync all", 1); check("up to date", wait_for(lambda: "Up to date" in l.names() and "Biology" in l.names())); names = l.names(); print([n for n in names if n in ("Algebra", "Biology", "Chemistry")]); l.shot(part + "1")
    l.tap("Biology", 1.5); l.tap(next(n for n in l.names() if n.startswith("Ideas") and "today" in n), 3); l.shot(part + "2"); check("no error", not any("error" in n.lower() for n in l.names()))
    if part == "new":
        check("the order from the tablet", [n for n in names if n in ("Algebra", "Biology", "Chemistry")][:3] == ["Chemistry", "Algebra", "Biology"]); check("it is a whiteboard", "Show everything" in l.names()); l.do("wheel 700 500 5 ctrl"); time.sleep(1.5); l.shot("new3"); l.do("wheel 700 500 -9 ctrl"); time.sleep(1.5); l.do("wheel 700 500 -9"); time.sleep(1.5); l.shot("new4"); l.tap("Show everything", 1.5); l.shot("new5"); l.tap("Back to Biology", 1); l.tap("Back to Home", 1); check("Back to Home", "Recent" in l.names())
print("BAD: " + "; ".join(bad) if bad else "Everything works.")
