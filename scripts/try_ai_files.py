"""Files for AI on the laptop: one zip in the real Downloads folder, shown in the Explorer, twice with the same name, and nothing left over.
Before: an empty app/desktop/build/drive-data, and gradlew :app:desktop:drive. Removes only the two zips that it made itself."""
import glob, os, subprocess, time, zipfile
from laptop import Laptop
NAME = "Zip try 4711"; bad = []; HERE = os.path.dirname(os.path.abspath(__file__)); TMP = os.path.join(HERE, "..", "app", "desktop", "build", "drive-data", "tmp")
def check(what, ok): print(("ok   " if ok else "BAD  ") + what, flush=True); ok or bad.append(what)
def power(c): return subprocess.run(["powershell", "-NoProfile", "-Command", c], capture_output=True, text=True).stdout.strip()
def wait_for(f, s=20):
    end = time.time() + s
    while time.time() < end:
        if f(): return True
        time.sleep(.4)
    return False
down = power("(New-Object -ComObject Shell.Application).Namespace('shell:Downloads').Self.Path"); mine = [os.path.join(down, NAME + e + ".zip") for e in ("", " (2)")]
assert os.path.isdir(down) and not any(os.path.exists(m) for m in mine)
# Only a window that shows one of the zips from here is closed.
SHOWN = "foreach ($w in (New-Object -ComObject Shell.Application).Windows()) { try { $n = ($w.Document.SelectedItems() | ForEach-Object { $_.Name }) -join ','; if ($n -like '" + NAME + "*') { $n; $w.Quit() } } catch {} }"
l = Laptop(); time.sleep(5); l.do("size 1400 1000"); has = lambda t: any(t in n for n in l.names())
if "Later" in l.names(): l.tap("Later", 1)
print(l.names()[:25])
try:
    if "Use it offline" in l.names(): l.tap("Use it offline", 1)
    if not has("Zip folder"): l.tap("New folder", 1); l.do("type Zip folder"); l.tap("Create folder", 1.5)
    l.tap("Zip folder", 1.5)
    if has(NAME): l.tap(NAME, 1.5)
    else: l.tap("New lecture", 1); l.do("type " + NAME); l.tap("Create lecture", 1.5)
    l.tap("Note", 1); l.shot("ai2"); print(l.names()[-30:])
    l.do("type Long"); l.tap("Endless A4"); l.tap("Create note", 2); l.do("drag 600 400 800 600"); time.sleep(1); l.tap("Back to " + NAME, 1.5)
    for i, path in enumerate(mine):
        l.tap("Get files for AI", 1.5); check("splitting is offered", has("Split endless pages into A4 pages")); l.shot(f"ai3{i}"); l.tap("Get files", 1)
        check("the window names the zip", wait_for(lambda: has(os.path.basename(path)))); l.shot(f"ai4{i}"); check("it is in Downloads", os.path.exists(path))
        with zipfile.ZipFile(path) as z: print("     in it:", z.namelist()); check("with the note in it", z.namelist() == ["Long.pdf"] and z.testzip() is None)
        shown = []; check("the Explorer shows it", wait_for(lambda: shown.append(power(SHOWN)) or shown[-1] != "", 15)); print("     selected:", shown[-1]); check("nothing is left over", not os.path.exists(os.path.join(TMP, "ai")) and not glob.glob(os.path.join(TMP, "*.pdf"))); l.tap("Done", 1)
finally:
    for m in mine:
        if os.path.exists(m): os.remove(m)
print("BAD: " + "; ".join(bad) if bad else "Everything works.")
