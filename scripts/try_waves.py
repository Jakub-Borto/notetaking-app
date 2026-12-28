"""Jumping in a long recording while it plays: do the sound waves appear? (build/hour.m4a, one hour)
Before: gradlew :data:onedrive:fakeCloud; for the tablet an emulator and :app:android:assembleFast; for the laptop gradlew :app:desktop:drive -Pfake=http://127.0.0.1:8787 with an empty app/desktop/build/drive-data, after the tablet part.
`try_waves.py tablet`, `try_waves.py jump <name for the pictures>`, `try_waves.py laptop <name>`."""
from droid import *
P = "app.notetaking.personal.dev"; ID = "11111111-2222-3333-4444-555555555555"; NAME = sys.argv[2] if len(sys.argv) > 2 else "w"
WAIT = float(os.environ.get("WAIT", "3")); SPOTS = (.62, .23, .81, .4)
if sys.argv[1] == "laptop":
    from laptop import Laptop
    l = Laptop(); end = time.time() + 30
    while True:
        # The window comes a moment after the program.
        try: l.do("size 1400 1000"); break
        except AssertionError:
            if time.time() > end: raise
            time.sleep(.5)
    time.sleep(1)
    if "Connect OneDrive" in l.names(): l.tap("Connect OneDrive", 1)
    if "Save" in l.names(): l.do("type " + ID); l.tap("Save", 3)
    if "Close" not in l.names():
        l.tap("Home", 1); l.tap("Sync all", 1); end = time.time() + 40
        while "Lecture 3" not in l.names() and time.time() < end: time.sleep(.5)
        l.tap("Lecture 3", 1.5); end = time.time() + 40
        while time.time() < end:
            l.tap(next(n for n in l.names() if n.startswith("Hour")), 1.5)
            if "Play" in l.names(): break
            if "Close" in l.names(): l.tap("Close", 2)
    b = [n for n in l.names() if n.startswith("Position")]; l.tap("2×"); l.tap("Play", .5) if "Play" in l.names() else None; l.shot(f"{NAME}s")
    # The timeline is found by its label: a press in its middle, then to the sides of it.
    for i, x in enumerate(SPOTS):
        l.do(f"drag {int(250 + 900 * x) - 30} {Y} {int(250 + 900 * x)} {Y}") if (Y := int(os.environ.get("TIMELINE_Y", "518"))) else l.tap("Position"); time.sleep(.1); l.shot(f"{NAME}{i}")
else:
    d = Droid(P, "app.notetaking.android.MainActivity")
    if sys.argv[1] == "tablet":
        print(d.install("app/android/build/outputs/apk/fast/android-fast.apk")); d.sh(f"pm clear {P}"); d.adb("root"); time.sleep(1.5); d.adb("reverse", "tcp:8787", "tcp:8787"); uid = d.sh(f"stat -c %u /data/data/{P}").strip().splitlines()[-1]
        d.sh(f"mkdir -p /data/data/{P}/files", f"echo http://127.0.0.1:8787 > /data/data/{P}/files/fake-cloud.txt", f"chown -R {uid}:{uid} /data/data/{P}/files", f"restorecon -R /data/data/{P}/files")
        d.adb("push", os.path.join(ROOT, "build/hour.m4a"), "/sdcard/Download/Hour.m4a"); d.sh("am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/Hour.m4a")
        d.start(2.5); d.tap("Connect OneDrive", wait=1); d.type(ID); d.tap("Save", wait=3); d.tap("New"); d.tap("Lecture"); d.type("Lecture 3"); d.tap("Create lecture", wait=1.5); d.tap("Import", wait=2.5)
        if not any("Hour.m4a" in t for t in d.texts()): d.tap("Show roots", wait=1); d.tap("Downloads", wait=1.5)
        d.tap("Hour.m4a", wait=4); d.tap("Sync lecture", wait=6)
    if "Play" not in d.texts() and "Pause" not in d.texts(): d.tap("Hour", exact=False, wait=2)
    if "Play" in d.texts(): d.tap("Play", wait=.5)
    b = d.find("Position")
    for i, x in enumerate(SPOTS): d.tap_at(int(b[0] + (b[2] - b[0]) * x), (b[1] + b[3]) // 2 + 20, WAIT); d.shot(f"{NAME}{i}")
    print([t for t in d.texts() if re.fullmatch(r"[\d:]+", t)], "crashes:", d.crashes())
