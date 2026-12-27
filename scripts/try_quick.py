"""Stage 9: the real Windows app and the tablet app, paired and syncing directly.
Before: gradlew :data:onedrive:fakeCloud and gradlew :app:desktop:drive -Pfake=http://127.0.0.1:8787. The emulator's network is separate, so the laptop gets its address by hand."""
from droid import *; from laptop import Laptop
PORT = 8787; P = "app.notetaking.personal.dev"; d = Droid(P, "app.notetaking.android.MainActivity"); d.adb("root"); time.sleep(1.5)
d.adb("uninstall", P); print(d.install("app/android/build/outputs/apk/fast/android-fast.apk")); d.adb("reverse", f"tcp:{PORT}", f"tcp:{PORT}"); d.adb("forward", "tcp:27816", "tcp:27816")
uid = d.sh(f"stat -c %u /data/data/{P}").strip().splitlines()[-1]; d.sh(f"mkdir -p /data/data/{P}/files", f"echo http://127.0.0.1:{PORT} > /data/data/{P}/files/fake-cloud.txt", f"chown -R {uid}:{uid} /data/data/{P}/files", f"restorecon -R /data/data/{P}/files")
d.first(3); d.tap("Settings", wait=1); d.tap("Connect", wait=1); d.type("11111111-2222-3333-4444-555555555555"); d.tap("Save", wait=2.5); d.tap("Home", wait=1); d.tap("New", wait=.8); d.tap("Note", wait=.8); d.type("Quick note"); d.tap("Create note", wait=2); d.tap("Sync note", wait=2)
l = Laptop(); l.tap("Home"); l.tap("Sync all", 2); l.tap("Settings"); l.tap("Pair new", 1); l.shot("q1"); code = next(n for n in l.names() if "type it there" in n).split(": ")[1]; print("code has", len(code), "signs")
d.tap("Home", wait=1); d.tap("Settings", wait=1); d.tap("Pair new", wait=1); d.tap("Or type the code", wait=.5) if "Or type the code" in d.texts() else None; d.type(code.lower()); d.shot("q2"); d.tap("Pair", wait=1.5)
l.tap("Tablet not found?", .6); l.do("type 127.0.0.1"); l.tap("Save", 3); l.shot("q3"); print("laptop:", [n for n in l.names() if "Paired" in n or "onnected" in n]); l.tap("Done"); d.shot("q4"); print("tablet:", [t for t in d.texts() if "onnected" in t])
l.tap("Home"); l.tap("Quick note, today", 1.5); d.tap("Home", wait=1); d.tap("Quick note, today", wait=1.5)
VirtualPen(d).line(loops(700, 600), .35).away().run(); l.do("drag 500 500 800 510"); time.sleep(1); l.shot("q5"); d.shot("q6"); print("state on the laptop:", [n for n in l.names() if "Quick sync" in n]); print(d.crashes())
print(sheet("q1.png:0,0,1920,1200:0.4", "q2.png:0,0,2800,1752:0.27", "q3.png:0,0,1920,1200:0.4", "q4.png:0,0,2800,1752:0.27", "q5.png:0,0,1920,1200:0.4", "q6.png:0,0,2800,1752:0.27"))
