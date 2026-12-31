"""Stage 7 with the real GitHub: checks a published version like the apps do, then lets an installed older version update itself.
Usage: try_release.py <new version> <zip of the older version> [local].  With "local" the new version comes from this computer
(app/desktop/build/release and the tablet app), to try an update before it is published. Works next to an app that is being used: it only touches its own folder and process."""
import base64, hashlib, json, os, re, shutil, subprocess, sys, time, urllib.request, zipfile
sys.path.insert(0, os.path.dirname(__file__)); from laptop import Laptop
ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..")); W = os.path.join(ROOT, "tools/downloads/release-trial"); V, OLD = sys.argv[1], sys.argv[2]; NAME = "Notetaking App"
page = re.search(r"github\.com[/:](.+?)(\.git)?$", subprocess.run(["git", "remote", "get-url", "origin"], cwd=ROOT, capture_output=True, text=True).stdout.strip()).group(1); page = f"https://github.com/{page}/releases"
def get(u):
    # Continues where the connection was cut, like the app does.
    have = b""
    for i in range(30):
        try:
            with urllib.request.urlopen(urllib.request.Request(u, headers={"Range": f"bytes={len(have)}-"} if have else {}), timeout=30) as r:
                if have and r.status != 206: have = b""
                size = len(have) + int(r.headers.get("Content-Length", "0"))
                while b := r.read(1 << 16): have += b
                if len(have) >= size: return have
        except OSError as e: print("  connection:", str(e)[:70]); time.sleep(3)
    raise SystemExit("no connection: " + u)
shutil.rmtree(W, ignore_errors=True); os.makedirs(W); local = "local" in sys.argv[3:]
if local:
    import http.server, threading
    rel = f"{W}/site/download/v{V}"; os.makedirs(rel); os.makedirs(f"{W}/site/latest/download"); page = "http://127.0.0.1:8789"; x = V.split(".")
    shutil.copy(f"{ROOT}/app/desktop/build/release/notetaking-app-windows-{V}.zip", rel); shutil.copy(f"{ROOT}/app/android/build/outputs/apk/release/android-release.apk", f"{rel}/notetaking-app-android-{V}.apk")
    text = open(f"{ROOT}/CHANGELOG.md", encoding="utf-8").read().split(f"## {V}\n", 1)[1].split("\n## ", 1)[0]; open(f"{W}/notes.txt", "w", encoding="utf-8", newline="\n").write(text)
    print(subprocess.run(["bash", "scripts/release-info.sh", rel.replace("\\", "/"), V, str(int(x[0]) * 10000 + int(x[1]) * 100 + int(x[2])), f"{W}/notes.txt".replace("\\", "/"), f"{ROOT}/secrets/update-key.pem".replace("\\", "/")], cwd=ROOT, check=True, capture_output=True, text=True).stdout.strip())
    for f in ("update.json", "update.json.sig"): shutil.move(f"{rel}/{f}", f"{W}/site/latest/download/{f}")
    class H(http.server.SimpleHTTPRequestHandler):
        def __init__(s, *a): super().__init__(*a, directory=W + "/site")
        def log_message(s, *a): pass
    threading.Thread(target=http.server.ThreadingHTTPServer(("127.0.0.1", 8789), H).serve_forever, daemon=True).start()
info, sig = get(page + "/latest/download/update.json"), get(page + "/latest/download/update.json.sig")
key = re.search(r'UPDATE_KEY = "([^"]+)"', open(ROOT + "/data/update/src/jvmShared/kotlin/app/notetaking/data/update/UpdateKey.kt").read()).group(1)
for n, b in (("i", info), ("s", sig), ("k", base64.b64decode(key))): open(f"{W}/{n}", "wb").write(b)
print("signature:", subprocess.run(["openssl", "dgst", "-sha256", "-verify", "k", "-keyform", "DER", "-signature", "s", "i"], cwd=W, capture_output=True, text=True).stdout.strip()); u = json.loads(info); print(u["version"], u["build"], repr(u["notes"])); assert u["version"] == V
for d in ("windows", "android"):
    b = get(f"{page}/download/v{V}/{u[d]['file']}"); print(d, u[d]["file"], len(b), "as signed:", len(b) == u[d]["size"] and hashlib.sha256(b).hexdigest() == u[d]["sha256"]); open(f"{W}/{u[d]['file']}", "wb").write(b)
zipfile.ZipFile(OLD).extractall(W); app = f"{W}/{NAME}"; cfg = f"{app}/app/{NAME}.cfg"; t = open(cfg).read(); old = re.search(r"versions\\([0-9.]+)\\runtime", t).group(1)
t = t.replace("app.mainclass=app.notetaking.desktop.MainKt", "app.mainclass=app.notetaking.desktop.Driver\napp.classpath=" + os.path.join(ROOT, "app/desktop/build/classes/kotlin/test")) + "\n[ArgOptions]\narguments=8790\n"
if local: t = re.sub(r"-Dapp\.updates=\S+", "-Dapp.updates=" + page, t)
open(cfg, "w").write(t); open(f"{app}/versions/{old}/launch.cfg", "w").write(t)
mine = "Get-Process | ? { $_.Path -like '*\\release-trial\\*' -and $_.MainWindowHandle -ne 0 }"; ps = lambda c: subprocess.run(["powershell", "-NoProfile", "-Command", c], capture_output=True, text=True).stdout.strip()
subprocess.Popen([f"{app}/{NAME}.exe"], cwd=app, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
l = Laptop(); time.sleep(2); l.tap("Use it offline"); l.tap("New"); l.tap("Note"); l.do("type Before the update"); l.tap("Create note", 1.5); l.do("drag 500 350 800 360"); time.sleep(1); l.tap("Home"); end = time.time() + 120
while "Update ready" not in l.names() and time.time() < end: time.sleep(.5)
print("offered:", "Update ready" in l.names()); l.tap("Update ready", 1); print([n for n in l.names() if "Version" in n or "update" in n]); l.tap("Install", 0); end = time.time() + 90; sign = f"{app}/data/tmp-started.txt"
while time.time() < end and not (os.path.exists(sign) and open(sign).read() == V): time.sleep(.3)
time.sleep(3); print("runs:", open(sign).read(), "was", old, "| starts with", re.search(r"versions\\([0-9.]+)\\runtime", open(cfg).read()).group(1), "| backups", sorted(os.listdir(app + "/data/notes/backups")))
print(subprocess.run(["powershell", "-NoProfile", "-ExecutionPolicy", "Bypass", "-File", os.path.join(ROOT, "scripts/window.ps1"), NAME, os.path.join(ROOT, "tools/downloads/shots/release.png"), app.replace("/", "\\")], capture_output=True, text=True).stdout.strip())
print("closed:", ps(mine + " | % { $_.CloseMainWindow() }"))
