"""SYNC-10 and SYNC-11 with both real apps: hard kills, an old copy of the notes put back, an emptied and a damaged OneDrive, deleting while the other one writes.
Before: an emulator, gradlew :app:android:assembleFast, and gradlew :data:onedrive:fakeCloud. The script starts and kills its own laptop app."""
from droid import *
from laptop import Laptop
import shutil, subprocess
PORT = 8787; P = "app.notetaking.personal.dev"; CLOUD = os.path.join(ROOT, "data/onedrive/build/fake-cloud"); ID = "11111111-2222-3333-4444-555555555555"; DATA = os.path.join(ROOT, "app/desktop/build/drive-data")
bad = []
def check(what, ok): print(("ok   " if ok else "LOST ") + what, flush=True); ok or bad.append(what)
def pid():
    o = subprocess.run(["powershell", "-NoProfile", "-Command", "(Get-CimInstance Win32_Process -Filter \"name='java.exe'\" | Where-Object { $_.CommandLine -match 'app.notetaking.desktop.Driver' }).ProcessId"], capture_output=True, text=True).stdout.split(); return o[0] if o else None
def laptop():
    subprocess.Popen(["bash", os.path.join(ROOT, "gradlew"), "-q", ":app:desktop:drive", f"-Pfake=http://127.0.0.1:{PORT}"], cwd=ROOT, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL); l = Laptop(); time.sleep(2.5); return l
def kill():
    p = pid()
    if not p: return
    subprocess.run(["taskkill", "/F", "/PID", p], capture_output=True)
    while pid(): time.sleep(.2)
def folder(l, name, wait=1.2):
    for _ in range(4):
        l.tap("New", .3)
        if wait_for(lambda: "Import a PDF" in l.names(), "menu", 3): break
    l.tap("Folder"); l.do("type " + name); l.tap("Create folder", wait)
def wait_for(f, what, s=25):
    end = time.time() + s
    while time.time() < end:
        try:
            if f(): return True
        except AssertionError: pass
        time.sleep(.4)
    return False
def sync(l): l.tap("Sync all", .5); return wait_for(lambda: "Up to date" in l.names(), "synced")
def switch(n): open(os.path.join(CLOUD, n), "w").close()
def on_tablet(*names):
    d.tap("Sync all", wait=1); ok = wait_for(lambda: all(n in d.texts() for n in names), names); return ok
def connect_tablet():
    d.sh(f"pm clear {P}"); d.adb("root"); time.sleep(1.5); d.adb("reverse", f"tcp:{PORT}", f"tcp:{PORT}"); uid = d.sh(f"stat -c %u /data/data/{P}").strip().splitlines()[-1]
    d.sh(f"mkdir -p /data/data/{P}/files", f"echo http://127.0.0.1:{PORT} > /data/data/{P}/files/fake-cloud.txt", f"chown -R {uid}:{uid} /data/data/{P}/files", f"restorecon -R /data/data/{P}/files")
    d.start(2.5); d.tap("Connect OneDrive", wait=1); d.type(ID); d.tap("Save", wait=3)

if pid(): kill()
shutil.rmtree(DATA, ignore_errors=True); shutil.rmtree(DATA + "-old", ignore_errors=True)
for f in ("offline", "silent"):
    if os.path.exists(os.path.join(CLOUD, f)): os.remove(os.path.join(CLOUD, f))
switch("empty"); time.sleep(1.5); l = laptop(); print([n for n in l.names()][:40])
if "Connect OneDrive" in l.names(): l.tap("Connect OneDrive", 1)
if "Save" in l.names(): l.do("type " + ID); l.tap("Save", 3)
folder(l, "First"); check("the laptop syncs", sync(l))
# killed right after the button
folder(l, "Before the kill", .25); kill(); l = laptop(); check("a folder made a quarter of a second before the app was killed", "Before the kill" in l.names())
d = Droid(P, "app.notetaking.android.MainActivity"); d.install("app/android/build/outputs/apk/fast/android-fast.apk"); connect_tablet(); sync(l)
check("both folders on the tablet", on_tablet("First", "Before the kill"))
# an old copy of the notes comes back
kill(); shutil.copytree(DATA, DATA + "-old"); l = laptop(); folder(l, "After the copy"); sync(l); kill()
shutil.rmtree(DATA); shutil.copytree(DATA + "-old", DATA); l = laptop(); folder(l, "After going back"); sync(l); sync(l); l.shot("k1")
check("old copy put back: the laptop has everything", all(n in l.names() for n in ("First", "Before the kill", "After the copy", "After going back")))
check("old copy put back: the tablet has everything", on_tablet("After the copy", "After going back")); d.shot("k2")
# written on the tablet, killed in the middle of the next line
d.tap("New"); d.tap("Note"); d.type("Tablet note"); d.tap("Create note", wait=2)
VirtualPen(d).line(loops(700, 600), .35).line(loops(700, 800), .35).away().run(); d.stop(); d.start(3)
d.shot("k3"); d.tap("Sync note", wait=2.5); check("no error on the tablet after the kill", not d.crashes())
# everything in OneDrive is deleted, then all operation files are cut in half
for n in ("empty", "damage"):
    switch(n); time.sleep(1.5); sync(l); time.sleep(3); sync(l); d.stop(); d.start(3)
    if "Home" in d.texts(): d.tap("Home", wait=1)
    d.tap("Sync all", wait=3); sync(l); connect_tablet()
    if n == "damage": check("damage: a new tablet does not say that everything is fine", "Up to date" not in d.texts()); d.shot("k-damaged")
    sync(l)
    check(f"{n}: a new tablet still gets everything", on_tablet("First", "Before the kill", "After the copy", "After going back", "Tablet note")); d.shot("k-" + n)
check("the laptop has the tablet's note", wait_for(lambda: any("Tablet note" in n for n in l.names()), "note")); l.shot("k4")
# deleted on the laptop while the tablet, without a connection, works in it
switch("offline"); time.sleep(1.2); d.tap("Tablet note", exact=False, wait=2); VirtualPen(d).line(loops(700, 1000), .35).away().run(); time.sleep(1); d.shot("k5"); os.remove(os.path.join(CLOUD, "offline"))
sync(l); time.sleep(1); l.do("key VK_ESCAPE"); d.tap("Sync note", wait=3); d.stop(); d.start(3); connect_tablet(); d.tap("Tablet note", exact=False, wait=2); d.shot("k6")
print("crashes:", d.crashes()); print("LOST: " + ", ".join(bad) if bad else "Nothing was lost."); kill()
