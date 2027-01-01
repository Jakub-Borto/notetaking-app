"""MD files for prompts with both real apps and a pretended OneDrive: added on the laptop through Windows' own file window, there on the tablet after a sync,
replaced on the tablet through Android's file window, and back on the laptop in the zip in Downloads.
Needs an emulator and gradlew :app:android:assembleFast. It starts and stops everything else itself, and removes only the zip that it made."""
from droid import *
from laptop import Laptop
import ctypes, shutil, zipfile
PORT = 8787; P = "app.notetaking.personal.dev"; ID = "11111111-2222-3333-4444-555555555555"; DATA = os.path.join(ROOT, "app/desktop/build/drive-data"); W = os.path.join(ROOT, "tools/downloads/prompt-trial"); NAME = "Prompt try 4712"
bad = []; d = Droid(P, "app.notetaking.android.MainActivity"); u = ctypes.windll.user32
def check(what, ok): print(("ok   " if ok else "BAD  ") + what, flush=True); ok or bad.append(what); return ok
def power(c): return subprocess.run(["powershell", "-NoProfile", "-Command", c], capture_output=True, text=True).stdout.strip()
def kill(what):
    for p in power(f"(Get-CimInstance Win32_Process -Filter \"name='java.exe'\" | Where-Object {{ $_.CommandLine -match '{what}' }}).ProcessId").split(): subprocess.run(["taskkill", "/F", "/PID", p], capture_output=True)
def run(*a): subprocess.Popen(["bash", os.path.join(ROOT, "gradlew"), "-q", *a], cwd=ROOT, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
def wait_for(f, s=20):
    end = time.time() + s
    while time.time() < end:
        try:
            if f(): return True
        except AssertionError: pass
        time.sleep(.4)
    return False
def has(text, s=15): return wait_for(lambda: any(text in t for t in d.texts()), s) or print("     there is:", d.texts()) or False
def has_l(text, s=15): return wait_for(lambda: any(text in t for t in l.names()), s) or print("     there is:", l.names()) or False
def windows_file(path):
    """Fills in Windows' own file window by messages, without the real keyboard and mouse."""
    u.FindWindowW.restype = u.FindWindowExW.restype = u.GetDlgItem.restype = ctypes.c_void_p; box = []
    check("Windows asks for the file", wait_for(lambda: (h := u.FindWindowW("#32770", "Choose the MD file")) and not box.append(h)))
    found = []; CB = ctypes.WINFUNCTYPE(ctypes.c_bool, ctypes.c_void_p, ctypes.c_void_p)
    def each(h, _):
        n = ctypes.create_unicode_buffer(64); u.GetClassNameW(ctypes.c_void_p(h), n, 64)
        if n.value == "Edit" and u.IsWindowVisible(ctypes.c_void_p(h)): found.append(h)
        return True
    time.sleep(1); u.EnumChildWindows(ctypes.c_void_p(box[0]), CB(each), None); u.SendMessageW(ctypes.c_void_p(found[0]), 0x000C, 0, ctypes.c_wchar_p(path)); time.sleep(.3); u.PostMessageW(ctypes.c_void_p(box[0]), 0x0111, 1, None); time.sleep(1.5)

for w in ("FakeCloud", "desktop.Driver"): kill(w)
for folder in (DATA, W, os.path.join(ROOT, "data/onedrive/build/fake-cloud")): assert wait_for(lambda: shutil.rmtree(folder, ignore_errors=True) or not os.path.exists(folder)), folder
os.makedirs(W); LONG = ("# What to do\r\n\r\n" + "Explain every slide. Größe ∑ 😀\r\n" * 1500).encode("utf8"); open(W + "/How to.md", "wb").write(LONG); open(W + "/From tablet.md", "wb").write(b"# New rules\n")
run(":data:onedrive:fakeCloud")
def answers():
    import socket
    try: socket.create_connection(("127.0.0.1", PORT), 1).close(); return True
    except OSError: return False
assert wait_for(answers, 60); run(":app:desktop:drive", f"-Pfake=http://127.0.0.1:{PORT}")
print(d.install("app/android/build/outputs/apk/fast/android-fast.apk")); d.sh(f"pm clear {P}"); d.adb("root"); time.sleep(1.5); d.adb("reverse", f"tcp:{PORT}", f"tcp:{PORT}")
uid = d.sh(f"stat -c %u /data/data/{P}").strip().splitlines()[-1]; F = f"/data/data/{P}/files"; d.sh(f"mkdir -p {F}", f"echo http://127.0.0.1:{PORT} > {F}/fake-cloud.txt", f"chown -R {uid}:{uid} {F}", f"restorecon -R {F}")
d.adb("push", W + "/From tablet.md", "/sdcard/Download/From tablet.md"); d.sh("am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d 'file:///sdcard/Download/From tablet.md'")
down = power("(New-Object -ComObject Shell.Application).Namespace('shell:Downloads').Self.Path"); mine = os.path.join(down, NAME + ".zip"); assert os.path.isdir(down) and not os.path.exists(mine)
try:
    l = Laptop(); assert wait_for(lambda: "Connect OneDrive" in l.names(), 40); l.do("size 1400 1000"); l.tap("Connect OneDrive", 1); 
    if "Save" in l.names(): l.do("type " + ID); l.tap("Save", 3)
    l.tap("Home", 1); l.tap("New folder", 1); l.do("type Zip folder"); l.tap("Create folder", 1.5); l.tap("Zip folder", 1.5); l.tap("New lecture", 1); l.do("type " + NAME); l.tap("Create lecture", 1.5)
    l.tap("Add own prompt", 1); l.do("type Short words"); l.tap("Add MD file", .2); windows_file(os.path.join(W, "How to.md").replace("/", "\\")); check("the file is in the window", has_l("How to.md")); l.shot("pf1"); l.tap("Save prompts", 1.5)
    check("the bar names it", has_l("Short words · With the file “How to.md”")); l.tap("Sync lecture", 1); check("the laptop is up to date", has_l("Up to date", 30))
    d.start(3); d.tap("Connect OneDrive", wait=1); d.type(ID); d.tap("Save", wait=3); check("the folder is on the tablet", has("Zip folder", 30)); d.tap("Zip folder", wait=1.5); check("and the lecture", wait_for(lambda: d.tap(NAME, wait=1.5) or True, 15))
    check("text and file are on the tablet", has("Short words · With the file “How to.md”")); d.shot("pf2"); d.tap("Edit prompt", wait=1.5); d.shot("pf3"); d.tap("Replace", wait=2.5)
    if not any("From tablet" in t for t in d.texts()): d.tap("Show roots", wait=1); d.tap("Downloads", wait=1.5)
    d.tap("From tablet.md", wait=2.5); check("Android's file is in the window", has("From tablet.md")); d.shot("pf4"); d.tap("Save prompts", wait=1.5); check("the bar on the tablet", has("With the file “From tablet.md”"))
    l.tap("Get files for AI", 1.5); l.tap("Copy prompt and get files", 1); check("one zip", wait_for(lambda: os.path.exists(mine)))
    with zipfile.ZipFile(mine) as z: check("the MD file is in it, byte for byte", z.read("How to.md") == LONG)
    os.remove(mine); l.tap("Done", 1); d.tap("Sync lecture", wait=1); check("the tablet is up to date", has("Up to date", 30)); l.tap("Sync lecture", 1); check("the new file is on the laptop", has_l("With the file “From tablet.md”", 30)); l.shot("pf5")
    l.tap("Get files for AI", 1.5); check("it comes along", has_l("From tablet.md comes along")); l.tap("Copy prompt and get files", 1); check("one zip", wait_for(lambda: os.path.exists(mine)))
    with zipfile.ZipFile(mine) as z: check("only the new file is in it", z.namelist() == ["From tablet.md"] and z.read("From tablet.md") == b"# New rules\n")
    check("no crash and no error", not d.crashes() and not any("went wrong" in n for n in l.names()))
finally:
    if os.path.exists(mine): os.remove(mine)
    for w in ("desktop.Driver", "FakeCloud"): kill(w)
    power("foreach ($w in (New-Object -ComObject Shell.Application).Windows()) { try { $n = ($w.Document.SelectedItems() | ForEach-Object { $_.Name }) -join ','; if ($n -like '" + NAME + "*') { $w.Quit() } } catch {} }")
print("BAD: " + "; ".join(bad) if bad else "Everything works.")
