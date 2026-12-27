"""Takes the picture of the fixed page "Look" as the tablet draws it. A test compares it with the PDF and with Windows.
Before: gradlew :data:storage:sampleData :app:android:assembleFast"""
from droid import *
P = "app.notetaking.personal.dev"; d = Droid(P, "app.notetaking.android.MainActivity"); F = f"/data/data/{P}/files"; d.adb("root"); time.sleep(1.5)
d.adb("uninstall", P); print(d.install("app/android/build/outputs/apk/fast/android-fast.apk")); d.first(3); d.stop()
d.adb("push", os.path.join(ROOT, "data/storage/build/sample/sample.db"), "/data/local/tmp/sample.db"); uid = d.sh(f"stat -c %u /data/data/{P}").strip().splitlines()[-1]
d.sh(f"rm -f {F}/notes/notes.db*", f"cp /data/local/tmp/sample.db {F}/notes/notes.db", f"chown -R {uid}:{uid} {F}/notes", f"restorecon -R {F}/notes"); d.first(4); d.tap("Look", wait=3)
if "Got it" in d.texts(): d.tap("Got it", wait=1.5)
time.sleep(1); d.shot("look"); print(d.crashes())
