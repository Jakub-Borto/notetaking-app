"""How long the finished Windows app needs until Home can be used, with large notes.
Before: gradlew :data:storage:sampleData, and gradlew :app:desktop:portableZip -Prelease."""
import os, shutil, subprocess, time
ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..")); A = os.path.join(ROOT, "tools/downloads/measure/Notetaking App")
for _ in range(20):
    for r, ds, fs in os.walk(os.path.dirname(A)):
        for f in fs: os.chmod(os.path.join(r, f), 0o666)
    shutil.rmtree(os.path.dirname(A), ignore_errors=True)
    if not os.path.exists(A): break
    time.sleep(1)
shutil.copytree(os.path.join(ROOT, "app/desktop/build/portable/Notetaking App"), A, ignore=shutil.ignore_patterns("data")); os.makedirs(A + "/data/notes"); shutil.copy(os.path.join(ROOT, "data/storage/build/sample/sample.db"), A + "/data/notes/notes.db")
sign = A + "/data/tmp-started.txt"; out = []
import glob
for i in range(7):
    if os.path.exists(sign): os.remove(sign)
    t = time.time(); subprocess.Popen([A + "/Notetaking App.exe"], cwd=A, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    while not os.path.exists(sign) and time.time() - t < 60: time.sleep(.005)
    out.append(round((time.time() - t) * 1000)); time.sleep(2)
    if i in (0, 6): print(open(A + "/data/logs/start-times.txt").read())
    if i == 1:
        # A minute later the app prepares the quick start by itself.
        t = time.time()
        while not glob.glob(A + '/data/start-*.jsa') and time.time() - t < 150: time.sleep(1)
        print('quick start prepared after', round(time.time() - t), 's', open(A + '/data/logs/quick-start.txt').read()[:600] if os.path.exists(A + '/data/logs/quick-start.txt') else 'no log')
    if i == 6: print(subprocess.run(["powershell", "-NoProfile", "-ExecutionPolicy", "Bypass", "-File", os.path.join(ROOT, "scripts/window.ps1"), "Notetaking App", os.path.join(ROOT, "tools/downloads/shots/release.png")], capture_output=True, text=True).stdout.strip())
    subprocess.run(["powershell", "-NoProfile", "-ExecutionPolicy", "Bypass", "-File", os.path.join(ROOT, "scripts/close.ps1"), "Notetaking App"], capture_output=True)
print("ms from the double click until Home can be used:", out)
for _ in range(20):
    for r, ds, fs in os.walk(os.path.dirname(A)):
        for f in fs: os.chmod(os.path.join(r, f), 0o666)
    shutil.rmtree(os.path.dirname(A), ignore_errors=True)
    if not os.path.exists(A): break
    time.sleep(1)
