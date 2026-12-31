"""DATA-9 on the tablet: how long Study needs with 3 subjects, 100 lectures, 3,000 items and 30,000 answers.
Before: an emulator or a tablet with a development build, and the database: BIG_DB=<file> scripts/g.sh :data:storage:jvmTest --tests "*DATA-9*" --rerun"""
from droid import *
P = "app.notetaking.personal.dev"; d = Droid(P, "app.notetaking.android.MainActivity"); F = f"/data/data/{P}/files"
d.adb("root"); time.sleep(1.5); print(d.install("app/android/build/outputs/apk/fast/android-fast.apk")); d.sh(f"pm clear {P}"); d.first(2); d.stop(); d.adb("push", sys.argv[1], "/data/local/tmp/big.db"); uid = d.sh(f"stat -c %u /data/data/{P}").strip().splitlines()[-1]
d.sh(f"rm -rf {F}/notes/notes.db*", f"cp /data/local/tmp/big.db {F}/notes/notes.db", f"chown -R {uid}:{uid} {F}/notes", f"restorecon -R {F}/notes"); d.adb("logcat", "-c"); d.start(6); d.shot("big-home"); print("on the screen:", d.texts()[:40])
if "Use it offline" in d.texts(): d.tap("Use it offline", wait=1)
if "Open" in d.texts(): d.tap("Open", wait=2); d.shot("big-study"); d.tap("Home", wait=1); d.tap("Open", wait=2)
print([l.split("Study calculated")[1] for l in d.adb("logcat", "-d").splitlines() if "Study calculated" in l]); print("crashes:", d.crashes())
