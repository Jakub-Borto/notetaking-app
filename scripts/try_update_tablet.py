"""Stage 7 on the tablet: a real update from one version to the next.  Builds the two versions itself when they are missing."""
from droid import *
import http.server, shutil, subprocess, threading
W = os.path.join(ROOT, "tools/downloads/update-tablet"); P = "app.notetaking.personal.dev"; bash = lambda *a: subprocess.run(["bash", *a], check=True, cwd=ROOT, capture_output=True, text=True).stdout.strip()
os.makedirs(W + "/r/latest/download", exist_ok=True); os.makedirs(W + "/r/download/v0.9.1", exist_ok=True)
for v in ("0.9.0", "0.9.1"):
    to = f"{W}/{v}.apk"
    if not os.path.exists(to) or "build" in sys.argv: bash("scripts/g.sh", ":app:android:assembleFast", f"-PappVersion={v}", "-Pupdates=http://127.0.0.1:8788/r"); shutil.copy(f"{ROOT}/app/android/build/outputs/apk/fast/android-fast.apk", to)
rel = W + "/r/download/v0.9.1"; [os.remove(f"{rel}/{f}") for f in os.listdir(rel)]; shutil.copy(f"{W}/0.9.1.apk", rel + "/notes-0.9.1.apk"); open(W + "/notes.txt", "w").write("The pen is faster\n")
print(bash("scripts/release-info.sh", rel.replace("\\", "/").replace(ROOT.replace("\\", "/") + "/", ""), "0.9.1", "901", W.replace("\\", "/") + "/notes.txt", ROOT.replace("\\", "/") + "/secrets/update-key.pem"))
for f in ("update.json", "update.json.sig"): shutil.move(f"{rel}/{f}", f"{W}/r/latest/download/{f}")
class H(http.server.SimpleHTTPRequestHandler):
    def __init__(s, *a): super().__init__(*a, directory=W)
    def log_message(s, *a): pass
threading.Thread(target=http.server.ThreadingHTTPServer(("127.0.0.1", 8789), H).serve_forever, daemon=True).start()
d = Droid(P, "app.notetaking.android.MainActivity"); d.adb("uninstall", P); print(d.install("tools/downloads/update-tablet/0.9.0.apk")); d.adb("reverse", "tcp:8788", "tcp:8789")
version = lambda: re.search(r"versionName=(\S+)", d.sh(f"dumpsys package {P}")).group(1)
d.first(2)
# The menu must stay open while "Update ready" appears next to it.
d.tap("New", wait=.5); seen = []
for _ in range(6): t = d.texts(); seen.append(("Lecture" in t, "Update ready" in t))
print("menu open, update offered:", seen); d.tap("Note", wait=1); d.type("Before the update"); d.tap("Create note", wait=1.5); VirtualPen(d).line(loops(700, 600), .35).away().run(); time.sleep(1); d.tap("Home", wait=6)
print("version", version(), "offered:", "Update ready" in d.texts()); d.tap("Update ready", wait=.8); d.shot("u1"); d.tap("Install", wait=2.5); d.shot("u2")
if version() == "0.9.0" and "Before the update, today" not in d.texts():  # Android asks for its permission
    print("page:", [t for t in d.texts()][:12])
    d.tap("Allow from this source", wait=1); d.key(4); time.sleep(1); time.sleep(3); d.shot("u3"); t = d.texts(); print("Android asks:", t[:8])
    for label in ("Update", "Install", "Update anyway"):
        if label in t and version() == "0.9.0": d.tap(label, wait=6); break
end = time.time() + 30
while version() != "0.9.1" and time.time() < end: time.sleep(1)
d.start(4, fresh=False); t = d.texts(); print("version now", version(), "said so:", "The update worked" in t, "note there:", any("Before the update" in x for x in t), "offered again:", "Update ready" in t); d.shot("u4"); print(d.crashes())
print("backups:", d.sh("run-as " + P + " ls files/notes/backups").split() or d.adb("root") and d.sh(f"ls /data/data/{P}/files/notes/backups").split()); print(sheet("u1.png:0,0,2800,1752:0.25", "u3.png:0,0,2800,1752:0.25"))
