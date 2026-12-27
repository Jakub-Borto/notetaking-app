"""Speed of the tablet app with large notes: starting, and writing on a page with 5,000 strokes while a PDF export and a sync run (PERF-1).
On an emulator the numbers are only a hint. Before: gradlew :data:storage:sampleData, and a build of the app (assembleFast)."""
from droid import *
P = "app.notetaking.personal.dev"; d = Droid(P, "app.notetaking.android.MainActivity", sys.argv[1] if len(sys.argv) > 1 else None); F = f"/data/data/{P}/files"
d.adb("root"); time.sleep(1.5); d.adb("uninstall", P); print(d.install("app/android/build/outputs/apk/fast/android-fast.apk")); d.first(3); d.stop()
d.adb("push", os.path.join(ROOT, "data/storage/build/sample/sample.db"), "/data/local/tmp/sample.db"); uid = d.sh(f"stat -c %u /data/data/{P}").strip().splitlines()[-1]
d.sh(f"rm -f {F}/notes/notes.db*", f"cp /data/local/tmp/sample.db {F}/notes/notes.db", f"chown -R {uid}:{uid} {F}/notes", f"restorecon -R {F}/notes", f"cmd package compile -m speed-profile -f {P}")
full = []
for i in range(6):
    d.stop(); time.sleep(1); d.adb("logcat", "-c"); d.sh(f"am start -W -n {P}/app.notetaking.android.MainActivity"); time.sleep(3)
    m = re.search(r"Fully drawn \S+: \+(?:(\d+)s)?(\d+)ms", d.adb("logcat", "-d")); full.append(int(m[1] or 0) * 1000 + int(m[2]) if m else None)
print("start until Home can be used, ms:", full); print([t for t in d.texts() if "pages" in t or "strokes" in t][:6])
def frames(): t = d.sh(f"dumpsys gfxinfo {P}"); g = lambda k: re.search(k + r": (\d+)", t); return int(g("Total frames rendered")[1]), int(g("Janky frames")[1]), [int(x) for x in re.findall(r"(?:50th|90th|95th|99th) percentile: (\d+)ms", t)[:4]]
if "Use it offline" in d.texts(): d.tap("Use it offline", wait=1)
d.tap("5000 strokes", wait=3); d.sh(f"dumpsys gfxinfo {P} reset")
def write(rows, y0): p = VirtualPen(d); [p.line(loops(600 + 60 * (i % 3), y0 + i * 60, n=90, r=26, step=9), .35, ms=4) for i in range(rows)]; p.away().run()
write(8, 500); print("writing on 5,000 strokes (frames, late ones, ms at 50/90/95/99%):", frames())
d.sh(f"dumpsys gfxinfo {P} reset"); d.tap("Export as PDF", wait=.6); d.tap("Export PDF", wait=0); d.key(4); write(8, 1050); print("the same while a PDF is exported:", frames()); d.key(4); d.shot("speed"); print(d.crashes())
