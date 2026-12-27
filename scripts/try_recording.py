"""Stage 8 on the tablet: recording with the screen off, killed in the middle, saved at the next start, and playing."""
from droid import *
P = "app.notetaking.personal.dev"; d = Droid(P, "app.notetaking.android.MainActivity"); d.adb("root"); time.sleep(1.5); F = f"/data/data/{P}/files"
if "keep" not in sys.argv: print(d.install("app/android/build/outputs/apk/fast/android-fast.apk")); d.sh(f"pm clear {P}", f"pm revoke {P} android.permission.RECORD_AUDIO")
d.start(3); d.tap("New", wait=.8); d.tap("Lecture", wait=.8); d.type("Lecture 3"); d.tap("Create lecture", wait=1.5); d.tap("Record", wait=2)
t = d.texts(); ask = [x for x in t if "While using" in x]; print("Android asks:", ask); 
if ask: d.tap(ask[0], wait=1.5)
if "Don’t allow" in d.texts() or "Allow" in d.texts(): d.tap("Allow", wait=1.5)
print("dialog:", [x for x in d.texts() if "ecord" in x][:5]); d.tap("Keep writing", wait=1); d.shot("r1")
size = lambda: d.sh(f"ls -l {F}/recordings | grep aac").split()[4:5]
print("notification:", "Recording a lecture" in d.sh("dumpsys notification --noredact | grep -i 'android.title'")); a = size(); d.key(223); time.sleep(8); print("screen off:", a, "->", size()); d.key(224); d.sh("wm dismiss-keyguard"); time.sleep(1)
before = time.time(); full = size(); d.sh(f"kill -9 $(pidof {P})"); time.sleep(1); print("killed, on the disk:", full, "->", size()); d.start(5); t = d.texts(); print("after the crash:", [x for x in t if "ecording" in x], d.sh(f"ls {F}/recordings").split()); d.shot("r2")
d.tap("Record", wait=5); d.tap("Stop and save", wait=3); print("second:", [x for x in d.texts() if "ecording" in x or "min" in x or " s" in x][:12]); d.tap("Recording 1", wait=2); d.shot("r3"); d.tap("Play", wait=2.5); print("plays:", [x for x in d.texts() if " / " in x]); d.tap("Close"); d.shot("r4"); print(d.crashes())
for f in d.sh(f"find {F}/files -type f").split(): d.adb("pull", f, os.path.join(SHOTS, "rec-" + os.path.basename(f)[:6] + ".m4a"))
print(sheet(*[f"r{i}.png:0,0,2800,1752:0.25" for i in range(1, 5)]))
