"""How far sending and getting is, and the scroll bar, in the real apps with a lot of notes (a copy in app/desktop/build/drive-data).
Before: gradlew :data:onedrive:fakeCloud with a file `slow` (milliseconds) in its folder, gradlew :app:desktop:drive -Pfake=http://127.0.0.1:8787, for the tablet an emulator and :app:android:assembleFast.
`try_progress.py laptop <folder> ... <note>` (or `scroll`), then `try_progress.py tablet` and `try_progress.py open <folder> ... <note>`, with the way to a long note."""
import re, sys, time
PATH = sys.argv[2:]
ID = "11111111-2222-3333-4444-555555555555"; bad = []
def check(what, ok): print(("ok   " if ok else "BAD  ") + what, flush=True); ok or bad.append(what)
MOVING = re.compile(r"(Saving to OneDrive…|Sending|Getting|Tidying up|Sent|Got|Up to date|Saved|Offline|Couldn)")
def wait(f, s=15):
    start = time.time()
    while time.time() - start < s and not f(): time.sleep(.05)
    return time.time() - start
def follow(names, limit, end="Up to date"):
    """Every different thing the status line says, until everything is there."""
    said = []; start = time.time()
    while time.time() - start < limit:
        now = [n for n in names() if MOVING.match(n)]
        for n in now:
            if not said or n not in said: said.append(n); print(f"   {time.time() - start:5.1f} s  {n}", flush=True) if len(said) < 12 or len(said) % 15 == 0 else None
        if any(n.startswith(end) for n in now) and len(said) > 1: return said, time.time() - start
        time.sleep(.25)
    return said, None
if sys.argv[1] in ("laptop", "scroll"):
    from laptop import Laptop
    import os, subprocess; sys.stdout.reconfigure(encoding="utf-8")
    CLOUD = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../data/onedrive/build/fake-cloud"); HERE = os.path.dirname(os.path.abspath(__file__))
    l = Laptop(); time.sleep(1); l.do("size 1400 1000"); l.tap("Home", 1) if "Home" in l.names() else None
    if sys.argv[1] == "laptop":
        # Everything is gone from OneDrive, so it is sent again (SYNC-11). One request takes a twentieth of a second.
        open(os.path.join(CLOUD, "slow"), "w").write("60"); open(os.path.join(CLOUD, "empty"), "w").close(); time.sleep(1.5); l.tap("Sync all", .2)
        # Closing in the middle asks.
        end = time.time() + 20
        while time.time() < end and not any(re.match(r"Sending files", n) for n in l.names()): time.sleep(.1)
        subprocess.run(["powershell", "-NoProfile", "-Command", "(Get-Process java | Where-Object { $_.MainWindowHandle -ne 0 } | Select-Object -First 1).CloseMainWindow()"], stdout=subprocess.DEVNULL); time.sleep(.7); check("closing asks first", "Close when it’s done" in l.names()); l.shot("g1"); l.tap("Keep the app open", .3) if "Keep the app open" in l.names() else None
        said, took = follow(l.names, 60); l.shot("g2")
        check(f"everything is sent, after {took} s", took is not None); check("files were counted with megabytes", sum(bool(re.match(r"Sending files… \d+ of \d+, \d+ of \d+ MB", n)) for n in said) >= 5)
    # The fullest note, with the scroll bar: a press in its middle, and pulling it from there to the end.
    for n in PATH[:-1]: l.tap(n, .8)
    l.tap(next(n for n in l.names() if n.startswith(PATH[-1] + ",")), .3); print("   from the press on: the note is there after", round(wait(lambda: "Scroll" in l.names()), 2), "s")
    time.sleep(1); l.shot("g3"); l.tap("Scroll", 1); l.shot("g4"); l.do("drag 1373 600 1373 960"); time.sleep(1); l.shot("g5")
else:
    from droid import *; import os; sys.stdout.reconfigure(encoding="utf-8")
    P = "app.notetaking.personal.dev"; d = Droid(P, "app.notetaking.android.MainActivity")
    if sys.argv[1] == "tablet":
        open(os.path.join(ROOT, "data/onedrive/build/fake-cloud/slow"), "w").write("250")
        print(d.install("app/android/build/outputs/apk/fast/android-fast.apk")); d.sh(f"pm clear {P}"); d.adb("root"); time.sleep(1.5); d.adb("reverse", "tcp:8787", "tcp:8787"); uid = d.sh(f"stat -c %u /data/data/{P}").strip().splitlines()[-1]
        d.sh(f"mkdir -p /data/data/{P}/files", f"echo http://127.0.0.1:8787 > /data/data/{P}/files/fake-cloud.txt", f"chown -R {uid}:{uid} /data/data/{P}/files", f"restorecon -R /data/data/{P}/files"); d.adb("logcat", "-c")
        d.start(2.5); d.tap("Connect OneDrive", wait=1); d.type(ID); d.tap("Save", wait=.5); said, took = follow(d.texts, 60, "Getting files"); d.shot("h1")
        check(f"the notes are there after {took} s", took is not None); check("they were counted", sum(n.startswith("Getting notes…") for n in said) >= 3)
    else:
        for n in PATH[:-1]: d.tap(n, wait=1.2)
        d.tap(PATH[-1], exact=False, wait=1.2); d.shot("h2"); time.sleep(4); d.shot("h3"); d.sh(f"dumpsys gfxinfo {P} reset")
        for _ in range(6): d.swipe(1400, 1300, 1400, 300, 120, wait=.5)
        g = d.sh(f"dumpsys gfxinfo {P}"); print("  ", " | ".join(l.strip() for l in g.splitlines() if re.search("Total frames|Janky frames:|50th|95th", l))); d.shot("h4")
        print("  ", [l.strip() for l in d.sh(f"dumpsys meminfo {P}").splitlines() if "TOTAL PSS" in l]); check("no scroll bar on the tablet", "Scroll" not in d.texts()); check("no crash", not d.crashes())
print("BAD: " + "; ".join(bad) if bad else "Everything works.")
