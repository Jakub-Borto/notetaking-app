"""How long the finished Windows app needs until Home can be used, with large notes.
Before: gradlew :data:storage:sampleData, and gradlew :app:desktop:portableZip -Prelease."""
import os, shutil, subprocess, time
ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..")); A = os.path.join(ROOT, "tools/downloads/measure/Notetaking App"); shutil.rmtree(os.path.dirname(A), ignore_errors=True)
shutil.copytree(os.path.join(ROOT, "app/desktop/build/portable/Notetaking App"), A, ignore=shutil.ignore_patterns("data")); os.makedirs(A + "/data/notes"); shutil.copy(os.path.join(ROOT, "data/storage/build/sample/sample.db"), A + "/data/notes/notes.db")
sign = A + "/data/tmp-started.txt"; out = []
for i in range(5):
    if os.path.exists(sign): os.remove(sign)
    t = time.time(); subprocess.Popen([A + "/Notetaking App.exe"], cwd=A, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    while not os.path.exists(sign) and time.time() - t < 60: time.sleep(.005)
    out.append(round((time.time() - t) * 1000)); time.sleep(2)
    if i == 4: print(subprocess.run(["powershell", "-NoProfile", "-ExecutionPolicy", "Bypass", "-File", os.path.join(ROOT, "scripts/window.ps1"), "Notetaking App", os.path.join(ROOT, "tools/downloads/shots/release.png")], capture_output=True, text=True).stdout.strip())
    subprocess.run(["powershell", "-NoProfile", "-ExecutionPolicy", "Bypass", "-File", os.path.join(ROOT, "scripts/close.ps1"), "Notetaking App"], capture_output=True)
print("ms from the double click until Home can be used:", out); shutil.rmtree(os.path.dirname(A), ignore_errors=True)
