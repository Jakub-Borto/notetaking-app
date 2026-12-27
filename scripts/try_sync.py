"""Stage 6: the tablet and the Windows app sync through a pretended OneDrive.
Before: gradlew :data:onedrive:fakeCloud, and the Windows development build started with NOTES_FAKE_CLOUD=http://127.0.0.1:8787."""
from droid import *
import subprocess
PORT = 8787; P = "app.notetaking.personal.dev"; CLOUD = os.path.join(ROOT, "data/onedrive/build/fake-cloud")
d = Droid(P, "app.notetaking.android.MainActivity")
print(d.install("app/android/build/outputs/apk/fast/android-fast.apk")); d.sh(f"pm clear {P}"); d.adb("reverse", f"tcp:{PORT}", f"tcp:{PORT}")
d.adb("root"); time.sleep(1.5); d.adb("reverse", f"tcp:{PORT}", f"tcp:{PORT}")
uid = d.sh(f"stat -c %u /data/data/{P}").strip().splitlines()[-1]
d.sh(f"mkdir -p /data/data/{P}/files", f"echo http://127.0.0.1:{PORT} > /data/data/{P}/files/fake-cloud.txt", f"chown -R {uid}:{uid} /data/data/{P}/files", f"restorecon -R /data/data/{P}/files")
def cloud(): return open(os.path.join(CLOUD, "list.txt")).read()
def laptop(name): return ps("window.ps1", "Notetaking App (dev)", os.path.join(SHOTS, name + ".png"))
d.start(2.5); d.tap("Settings", wait=1); d.shot("y1")
d.tap("Connect", wait=1); d.type("00000000-0000-0000-0000-000000000000"); d.tap("Test connection", wait=1.5); d.shot("y2")
f = [n for n in d.tree() if "EditText" in (n.get("class") or "")]; d.sh("input keycombination 113 29", "input keyevent 67"); d.type("11111111-2222-3333-4444-555555555555"); d.tap("Test connection", wait=1.5); d.shot("y3"); d.tap("Save", wait=2.5); d.shot("y4")
d.tap("Home", wait=1); d.tap("New"); d.tap("Note"); d.type("Shared note"); d.tap("Create note", wait=2.5)
VirtualPen(d).line(loops(700, 600), .35).away().run(); time.sleep(.5); d.shot("y5"); d.tap("Sync note", wait=2); d.shot("y6"); print(cloud()); print(d.crashes())
