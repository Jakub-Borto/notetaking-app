"""The player for recordings with both real apps and one hour of sound (build/hour.m4a), and that the tablet app may not use the microphone.
Before: an emulator, gradlew :app:android:assembleFast, gradlew :data:onedrive:fakeCloud, and gradlew :app:desktop:drive -Pfake=http://127.0.0.1:8787 with an empty app/desktop/build/drive-data.
`try_player.py tablet`, then `try_player.py laptop`."""
from droid import *
P = "app.notetaking.personal.dev"; ID = "11111111-2222-3333-4444-555555555555"; bad = []
def check(what, ok): print(("ok   " if ok else "BAD  ") + what, flush=True); ok or bad.append(what)
def wait_for(f, s=60):
    start = time.time()
    while time.time() - start < s:
        try:
            if f(): return time.time() - start
        except AssertionError: pass
        time.sleep(.25)
    return None
if sys.argv[1] == "tablet":
    d = Droid(P, "app.notetaking.android.MainActivity"); print(d.install("app/android/build/outputs/apk/fast/android-fast.apk")); d.sh(f"pm clear {P}"); d.adb("root"); time.sleep(1.5); d.adb("reverse", "tcp:8787", "tcp:8787")
    check("no permission for the microphone", "RECORD_AUDIO" not in d.sh(f"dumpsys package {P}"))
    uid = d.sh(f"stat -c %u /data/data/{P}").strip().splitlines()[-1]; d.sh(f"mkdir -p /data/data/{P}/files", f"echo http://127.0.0.1:8787 > /data/data/{P}/files/fake-cloud.txt", f"chown -R {uid}:{uid} /data/data/{P}/files", f"restorecon -R /data/data/{P}/files")
    d.adb("push", os.path.join(ROOT, "build/hour.m4a"), "/sdcard/Download/Hour.m4a"); d.sh("am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/Hour.m4a")
    d.start(2.5); d.tap("Connect OneDrive", wait=1); d.type(ID); d.tap("Save", wait=3); d.tap("New"); d.tap("Lecture"); d.type("Lecture 3"); d.tap("Create lecture", wait=1.5); check("no button to record", "Record" not in d.texts()); d.tap("Import", wait=2.5)
    if not any("Hour.m4a" in t for t in d.texts()): d.tap("Show roots", wait=1); d.tap("Downloads", wait=1.5)
    d.tap("Hour.m4a", wait=4); d.tap("Hour", exact=False, wait=1); d.shot("r1"); t = wait_for(lambda: "Calculating the sound waves…" not in d.texts(), 180); check(f"sound waves of one hour on the emulator after about {(t or 0) + 1:.0f} s", t is not None); d.shot("r2")
    b = d.find("Position"); d.tap_at((b[0] * 3 + b[2]) // 4, (b[1] + b[3]) // 2, 1); check("a press on a quarter goes there", any(x.startswith(("14:", "15:")) for x in d.texts())); d.tap("2×"); d.tap("Play", wait=3); d.tap("Forward 10 seconds", wait=1); d.shot("r3"); b = d.find("Sound waves of 30 seconds. Drag to move"); y = (b[1] + b[3]) // 2; d.tap("Pause", wait=.8); t0 = [x for x in d.texts() if re.fullmatch(r"1[45]:\d\d", x)][0]; d.swipe(b[0] + (b[2] - b[0]) * 2 // 3, y, b[0] + (b[2] - b[0]) // 3, y, 600, wait=1.2); t1 = [x for x in d.texts() if re.fullmatch(r"1[45]:\d\d", x)][0]; sec = lambda t: int(t[:2]) * 60 + int(t[3:]); check(f"dragging a third of the width moves about 10 seconds: {t0} to {t1}", 7 <= sec(t1) - sec(t0) <= 12); d.shot("r4"); d.tap("Play", wait=1.5); check("it plays", "Pause" in d.texts()); d.tap("Close", wait=1); d.tap("Sync lecture", wait=4); check("no crash", not d.crashes())
else:
    from laptop import Laptop
    l = Laptop(); time.sleep(1); l.do("size 1400 1000")
    if "Connect OneDrive" in l.names(): l.tap("Connect OneDrive", 1)
    if "Save" in l.names(): l.do("type " + ID); l.tap("Save", 3)
    if "Home" in l.names(): l.tap("Home", 1)
    l.tap("Sync all", 1); wait_for(lambda: "Lecture 3" in l.names()); l.tap("Lecture 3", 4); l.tap(next(n for n in l.names() if n.startswith("Hour")), 0); check("the player opens", wait_for(lambda: "Play" in l.names(), 20) is not None); time.sleep(12); l.shot("s1")
    l.tap("Forward 10 seconds"); l.tap("Forward 10 seconds", .8); check("20 seconds", "00:20" in l.names()); l.tap("1.5×"); l.tap("Play", 3); check("it plays", "Pause" in l.names() and "00:20" not in l.names()); l.tap("Position", 1.5); check("a press in the middle goes there", any(n.startswith(("29:", "30:")) for n in l.names())); l.shot("s2"); time.sleep(2); l.shot("s3"); l.tap("Pause", .5); l.tap("Close")
print("BAD: " + "; ".join(bad) if bad else "Everything works.")
