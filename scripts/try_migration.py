"""A filled database from version 0.15.3, or from 2.0.1 with "study" as an argument, in the tablet app (Android's own SQLite): it opens, changes its format and loses nothing (DATA-8).
Needs a running emulator and a build of the app (assembleFast)."""
from droid import *
import sqlite3, tempfile
P = "app.notetaking.personal.dev"; d = Droid(P, "app.notetaking.android.MainActivity", None); STUDY = "study" in sys.argv; F = f"/data/data/{P}/files"
OLD = os.path.join(ROOT, "data/storage/src/jvmTest/resources", "format-3" if STUDY else "format-2", "notes.db")
def counts(path): c = sqlite3.connect(path); r = {t: c.execute(f"select count(*) from {t}").fetchone()[0] for t in ("op", "node", "page", "object") + (("item", "answer", "study_time") if STUDY else ())}, c.execute("pragma user_version").fetchone()[0], c.execute("pragma integrity_check").fetchone()[0], [r[0] for r in c.execute("select name from sqlite_master where type='table'")]; c.close(); return r
d.adb("root"); time.sleep(1.5); print(d.install("app/android/build/outputs/apk/fast/android-fast.apk")); d.first(2); d.stop()
d.adb("push", OLD, "/data/local/tmp/old.db"); uid = d.sh(f"stat -c %u /data/data/{P}").strip().splitlines()[-1]
d.sh(f"rm -rf {F}/notes/notes.db* {F}/notes/backups", f"cp /data/local/tmp/old.db {F}/notes/notes.db", f"chown -R {uid}:{uid} {F}/notes", f"restorecon -R {F}/notes")
d.adb("logcat", "-c"); d.start(4); d.shot("migrated"); print("on the screen:", d.texts()[:12]); print("crashes:", d.crashes()); d.stop(); time.sleep(.5)
with tempfile.TemporaryDirectory() as t:
    for end in ("", "-wal", "-shm"): d.adb("pull", f"{F}/notes/notes.db{end}", os.path.join(t, "new.db" + end))
    before, after = counts(OLD), counts(os.path.join(t, "new.db"))
print("before", before[:3]); print("after ", after[:3]); copies = d.sh(f"ls {F}/notes/backups").split(); print("copies:", copies); old = [c for c in copies if c.endswith("format2.db" if STUDY else "format1.db")]; assert old, "No copy from before the change"
with tempfile.TemporaryDirectory() as t: d.adb("pull", f"{F}/notes/backups/{old[0]}", os.path.join(t, "copy.db")); copy = counts(os.path.join(t, "copy.db")); print("the copy", copy[:3]); assert copy[:3] == before[:3]
assert before[1] == (2 if STUDY else 1) and after[1] == 3 and after[2] == "ok" and all(after[0][k] >= n for k, n in before[0].items()) and {"item", "answer", "study_time"} <= set(after[3]); print("OK")
