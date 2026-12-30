"""A damaged database in the tablet app: the damaged file is kept, and the notes come back from the copy (SAVE-5). Needs a running emulator and assembleFast."""
from droid import *
P = "app.notetaking.personal.dev"; d = Droid(P, "app.notetaking.android.MainActivity", sys.argv[1] if len(sys.argv) > 1 else None); F = f"/data/data/{P}/files"
d.adb("root"); time.sleep(1.5)
if len(sys.argv) < 3: print(d.install("app/android/build/outputs/apk/fast/android-fast.apk"))
d.first(2); d.stop(); d.adb("push", os.path.join(ROOT, "data/storage/src/jvmTest/resources/format-2/notes.db"), "/data/local/tmp/old.db"); uid = d.sh(f"stat -c %u /data/data/{P}").strip().splitlines()[-1]
d.sh(f"rm -rf {F}/notes/notes.db* {F}/notes/backups {F}/notes/damaged", f"cp /data/local/tmp/old.db {F}/notes/notes.db", f"chown -R {uid}:{uid} {F}/notes", f"restorecon -R {F}/notes"); d.start(4)
# The copy of the day is made in the background after the start.
for _ in range(45):
    copies = [c for c in d.sh(f"ls {F}/notes/backups 2>/dev/null").split() if c.endswith(".db")]
    if copies: break
    time.sleep(1)
print("copies before the damage:", copies); assert copies; d.stop(); time.sleep(.5)
# The first page has the list of tables. Without it nothing can be opened.
d.sh(f"rm -f {F}/notes/notes.db-wal {F}/notes/notes.db-shm", f"dd if=/dev/urandom of={F}/notes/notes.db bs=1 seek=100 count=3900 conv=notrunc"); size = d.sh(f"stat -c %s {F}/notes/notes.db").strip()
d.adb("logcat", "-c"); d.start(5); d.shot("damaged"); print("damaged file had", size, "bytes"); kept = d.sh(f"find {F}/notes/damaged -name notes.db -exec stat -c '%s %n' {{}} ';'").strip(); print("kept:", kept or "NOTHING"); seen = d.texts(); print("on the screen:", seen); print("crashes:", d.crashes())
assert size in kept and "First" in seen; print("OK")
