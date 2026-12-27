"""Stage 7 on Windows: a real update from one portable folder version to the next, and one that does not start.
Before: gradlew :app:desktop:portableZip -PappVersion=0.9.0 -Pupdates=http://127.0.0.1:8788/r, and the same for 0.9.1."""
import http.server, os, re, shutil, subprocess, sys, threading, time, zipfile
sys.path.insert(0, os.path.dirname(__file__)); from laptop import Laptop
ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..")); W = os.path.join(ROOT, "tools/downloads/update-trial"); REL = os.path.join(ROOT, "app/desktop/build/release"); NAME = "Notetaking App (dev)"
broken = "broken" in sys.argv; shutil.rmtree(W, ignore_errors=True); os.makedirs(W + "/site/r/latest/download"); os.makedirs(W + "/site/r/download/v0.9.1")
zipfile.ZipFile(f"{REL}/notetaking-app-windows-0.9.0.zip").extractall(W); app = f"{W}/{NAME}"
new = f"{W}/site/r/download/v0.9.1/notetaking-app-windows-0.9.1.zip"
if broken:
    with zipfile.ZipFile(f"{REL}/notetaking-app-windows-0.9.1.zip") as a, zipfile.ZipFile(new, "w") as b:
        for i in a.infolist():
            d = a.read(i); b.writestr(i.filename, d.replace(b"app.mainclass=app.notetaking.desktop.MainKt", b"app.mainclass=app.notetaking.desktop.Missing") if i.filename.endswith("launch.cfg") else d)
else: shutil.copy(f"{REL}/notetaking-app-windows-0.9.1.zip", new)
open(W + "/notes.txt", "w").write("Faster \"pens\"\nFewer bugs\n")
sh = lambda *a: subprocess.run(["bash", *a], check=True, cwd=ROOT, capture_output=True, text=True).stdout.strip()
print(sh("scripts/release-info.sh", "tools/downloads/update-trial/site/r/download/v0.9.1", "0.9.1", "901", f"{W}/notes.txt".replace("\\", "/"), f"{ROOT}/secrets/update-key.pem".replace("\\", "/")))
for f in ("update.json", "update.json.sig"): shutil.move(f"{W}/site/r/download/v0.9.1/{f}", f"{W}/site/r/latest/download/{f}")
class H(http.server.SimpleHTTPRequestHandler):
    def __init__(s, *a): super().__init__(*a, directory=W + "/site")
    def log_message(s, *a): pass
threading.Thread(target=http.server.ThreadingHTTPServer(("127.0.0.1", 8788), H).serve_forever, daemon=True).start()
# The old version runs with the driver from the test code, so that its buttons can be pressed. The new one is untouched.
cfg = f"{app}/app/{NAME}.cfg"; t = open(cfg).read(); cp = os.path.join(ROOT, "app/desktop/build/classes/kotlin/test")
t = t.replace("app.mainclass=app.notetaking.desktop.MainKt", "app.mainclass=app.notetaking.desktop.Driver\napp.classpath=" + cp) + "\n[ArgOptions]\narguments=8790\n"
open(cfg, "w").write(t); open(f"{app}/versions/0.9.0/launch.cfg", "w").write(t)
subprocess.Popen([f"{app}/{NAME}.exe"], cwd=app, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
l = Laptop(); time.sleep(2); l.tap("Use it offline"); l.tap("New"); l.tap("Note"); l.do("type Before the update"); l.tap("Create note", 1.5); l.do("drag 500 350 800 360"); time.sleep(1); l.tap("Home")
end = time.time() + 40
while "Update ready" not in l.names() and time.time() < end: time.sleep(.5)
print("offered:", "Update ready" in l.names(), sorted(os.listdir(app + "/versions"))); l.tap("Update ready", 1); print([n for n in l.names() if "Version" in n or "pens" in n]); t0 = time.time()
l.tap("Install", 0)
def current(): return re.search(r"versions\\([0-9.]+)\\runtime", open(cfg).read()).group(1)
def running(): return [x for x in subprocess.run(["powershell", "-NoProfile", "-Command", f"Get-Process | ? {{ $_.ProcessName -eq '{NAME}' -and $_.MainWindowHandle -ne 0 }} | % {{ $_.MainWindowTitle }}"], capture_output=True, text=True).stdout.splitlines() if x]
time.sleep(1.5); seen = current(); sign = f"{app}/data/tmp-started.txt"; end = time.time() + 60
want = "0.9.0" if broken else "0.9.1"
while time.time() < end and not (os.path.exists(sign) and open(sign).read() == want): time.sleep(.3)
time.sleep(3); print(f"after {time.time()-t0:.0f} s: tried {seen}, now {current()}, windows {running()}, backups {sorted(os.listdir(app + '/data/notes/backups'))}")
if broken: l = Laptop(); time.sleep(1); print("message:", [n for n in l.names() if "did not start" in n], "note there:", any("Before the update" in n for n in l.names()), "offered again:", "Update ready" in l.names())
print(subprocess.run(["powershell", "-NoProfile", "-ExecutionPolicy", "Bypass", "-File", os.path.join(ROOT, "scripts/window.ps1"), NAME, os.path.join(ROOT, "tools/downloads/shots/update.png")], capture_output=True, text=True).stdout.strip())
print(subprocess.run(["powershell", "-NoProfile", "-ExecutionPolicy", "Bypass", "-File", os.path.join(ROOT, "scripts/close.ps1"), NAME], capture_output=True, text=True).stdout.strip())
