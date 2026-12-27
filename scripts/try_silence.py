"""SYNC-8 and SYNC-9 with both real apps: OneDrive goes silent while the laptop sends a new folder, and the user presses "Sync all".
Before: an emulator, gradlew :data:onedrive:fakeCloud, and gradlew :app:desktop:drive -Pfake=http://127.0.0.1:8787."""
from droid import *
from laptop import Laptop
PORT = 8787; P = "app.notetaking.personal.dev"; CLOUD = os.path.join(ROOT, "data/onedrive/build/fake-cloud"); SILENT = os.path.join(CLOUD, "silent"); ID = "11111111-2222-3333-4444-555555555555"
l = Laptop(); time.sleep(2.5); 
if "Connect OneDrive" in l.names(): l.tap("Connect OneDrive", 1)
if "Save" in l.names(): l.do("type " + ID); l.tap("Save", 3)
print("laptop connected:", [n for n in l.names() if "Up to date" in n or "OneDrive at" in n][:1])
os.makedirs(CLOUD, exist_ok=True); open(SILENT, "w").close(); l.tap("New"); l.tap("Folder"); l.do("type From the laptop"); l.tap("Create folder", 2.5); l.tap("Sync all", 1); l.shot("s1"); time.sleep(8); l.shot("s2")
end = time.time() + 40
while "Details" not in l.names() and time.time() < end: time.sleep(.5)
print(f"gave up and said so after about {time.time() - end + 40 + 9:.0f} s:", "Details" in l.names()); l.shot("s3"); os.remove(SILENT)
l.tap("Sync all", 0); end = time.time() + 20
while "Up to date" not in l.names() and time.time() < end: time.sleep(.2)
print("synced after it answers again:", "Up to date" in l.names(), f"{time.time() - end + 20:.1f} s"); l.shot("s4")
d = Droid(P, "app.notetaking.android.MainActivity"); d.install("app/android/build/outputs/apk/fast/android-fast.apk"); d.sh(f"pm clear {P}"); d.adb("root"); time.sleep(1.5); d.adb("reverse", f"tcp:{PORT}", f"tcp:{PORT}")
uid = d.sh(f"stat -c %u /data/data/{P}").strip().splitlines()[-1]
d.sh(f"mkdir -p /data/data/{P}/files", f"echo http://127.0.0.1:{PORT} > /data/data/{P}/files/fake-cloud.txt", f"chown -R {uid}:{uid} /data/data/{P}/files", f"restorecon -R /data/data/{P}/files")
d.start(2.5); d.tap("Connect OneDrive", wait=1); d.type(ID); d.tap("Save", wait=4); d.tap("Sync all", wait=.6); d.shot("s5"); time.sleep(1.5); print("folder on the tablet:", "From the laptop" in d.texts()); print(d.crashes())
