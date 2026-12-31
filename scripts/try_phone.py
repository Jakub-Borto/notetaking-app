"""The phone with the real apps: an emulator with the screen of an S25 Ultra, the Windows app and a pretended OneDrive. Sharing into the app, waiting for
Wi-Fi, files in the background with a notification, a quiz that goes on on the laptop, and the daily backup.
Needs an emulator and gradlew :app:android:assembleFast. It starts and stops everything else itself, and puts the screen of the emulator back."""
from droid import *
from laptop import Laptop
import shutil
PORT = 8787; P = "app.notetaking.personal.dev"; ID = "11111111-2222-3333-4444-555555555555"; T = os.path.join(ROOT, "testdata/study/test-subject"); CLOUD = os.path.join(ROOT, "data/onedrive/build/fake-cloud"); DATA = os.path.join(ROOT, "app/desktop/build/drive-data")
bad = []; d = Droid(P, "app.notetaking.android.MainActivity"); began = time.time()
def check(what, ok): print(("ok   " if ok else "BAD  ") + f"{time.time() - began:4.0f} s  " + what, flush=True); ok or bad.append(what); return ok
def kill(what):
    for p in subprocess.run(["powershell", "-NoProfile", "-Command", f"(Get-CimInstance Win32_Process -Filter \"name='java.exe'\" | Where-Object {{ $_.CommandLine -match '{what}' }}).ProcessId"], capture_output=True, text=True).stdout.split(): subprocess.run(["taskkill", "/F", "/PID", p], capture_output=True)
def run(*a): subprocess.Popen(["bash", os.path.join(ROOT, "gradlew"), "-q", *a], cwd=ROOT, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
def wait_for(f, s=20):
    end = time.time() + s
    while time.time() < end:
        try:
            if f(): return True
        except (AssertionError, OSError): pass
        time.sleep(.3)
    return False
def has(text, s=15): return wait_for(lambda: any(text in t for t in d.texts()), s) or print("     there is:", d.texts()) or False
def cloud(): return open(os.path.join(CLOUD, "list.txt")).read()
def files(): return cloud().count("v1/files/")
def switch(name, text=None):
    p = os.path.join(CLOUD, name)
    if text is None: os.path.exists(p) and os.remove(p)
    else: open(p, "w").write(text)
def share(name, kind=""):
    """With Android's own Files app and share menu, like a person."""
    d.sh("am force-stop com.google.android.documentsui", "am start -a android.intent.action.VIEW_DOWNLOADS"); wait_for(lambda: name in d.texts(), 10); x, y = d.center(name); d.sh(f"input swipe {x} {y} {x} {y} 900"); time.sleep(.8)
    d.tap("Share", wait=1.5); wait_for(lambda: "Notetaking App (dev)" in d.texts(), 10); d.tap("Notetaking App (dev)", wait=1.5)
def turn(sideways): d.sh(f"settings put system user_rotation {1 if sideways else 0}"); time.sleep(1.5)

for w in ("FakeCloud", "desktop.Driver"): kill(w)
for folder in (DATA, CLOUD): assert wait_for(lambda: shutil.rmtree(folder, ignore_errors=True) or not os.path.exists(folder), 20), folder
run(":data:onedrive:fakeCloud"); d.adb("root"); time.sleep(1.5); d.sh("wm size 1080x2340", "wm density 450", "settings put system accelerometer_rotation 0", "settings put system user_rotation 0", "svc wifi enable")
try:
    print(d.install("app/android/build/outputs/apk/fast/android-fast.apk")); d.sh(f"pm clear {P}", f"pm grant {P} android.permission.POST_NOTIFICATIONS"); d.adb("reverse", f"tcp:{PORT}", f"tcp:{PORT}")
    uid = d.sh(f"stat -c %u /data/data/{P}").strip().splitlines()[-1]; F = f"/data/data/{P}/files"; d.sh(f"mkdir -p {F}", f"echo http://127.0.0.1:{PORT} > {F}/fake-cloud.txt", f"chown -R {uid}:{uid} {F}", f"restorecon -R {F}")
    talk = os.path.join(ROOT, "tools/downloads/talk.m4a"); src = os.path.join(ROOT, "tools/downloads/Part 1.m4a")
    if not os.path.exists(src): d.adb("pull", "/sdcard/Download/Part 1.m4a", src)
    for a, b in ((src, "Talk.m4a"), (os.path.join(T, "Lecture 1 Addition - Slides.pdf"), "Slides1.pdf"), (os.path.join(T, "Lecture 1 Addition - AI note.pdf"), "Summary1.pdf"), (os.path.join(T, "Lecture 1 Addition - Quiz.zip"), "Quiz1.zip")):
        d.adb("push", a, f"/sdcard/Download/{b}"); d.sh(f"am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/{b}")
    print("     the recording:", os.path.getsize(src) // 1000, "KB"); assert wait_for(lambda: os.path.exists(os.path.join(CLOUD, "list.txt")), 150)

    # ---- the first start
    d.start(3); check("the first start explains the phone", has("Wait until your notes are here", 5)); d.shot("phone-1"); d.tap("Connect OneDrive", wait=1); d.type(ID); d.tap("Save", wait=2.5); check("connected", wait_for(lambda: "devices/" in cloud(), 15))

    # ---- sharing into the app, with a new lecture
    share("Slides1.pdf", "application/pdf"); check("the share menu leads into the app", has("Which lecture?")); d.shot("phone-2"); d.tap("New lecture", wait=1); d.type("Lecture 1 Addition"); d.shot("phone-3"); d.tap("Create lecture", wait=1); check("it asks what the PDF is", has("What is this PDF?")); d.tap("Slides", wait=1); check("the slides are in the new lecture", has("5 slides"))
    share("Summary1.pdf", "application/pdf"); has("Which lecture?"); d.tap("Lecture 1 Addition", wait=1, nth=-1); d.tap("AI notes", wait=1); check("the AI note too", has("1 file added", 6) or " 9150" in cloud())
    share("Quiz1.zip", "application/zip"); has("Which lecture?"); d.tap("Lecture 1 Addition", wait=1, nth=-1); check("the questions are checked first", has("11 questions are ready")); d.tap("Add 11 questions", wait=2)
    check("small files are in OneDrive", wait_for(lambda: files() == 6, 40)); big = str(os.path.getsize(src))

    # ---- without Wi-Fi: it asks before a recording goes
    d.sh("svc wifi disable"); time.sleep(3); share("Talk.m4a", "audio/mp4"); has("Which lecture?"); d.tap("Lecture 1 Addition", wait=1, nth=-1); check("without Wi-Fi it asks first", has("without Wi-Fi?", 25)); d.shot("phone-4"); check("nothing went before the answer", big not in cloud())
    d.tap("Wait for Wi-Fi", wait=2); check("the status says what waits", has("Waiting for Wi-Fi", 10)); d.shot("phone-5")

    # ---- Wi-Fi is back: it goes by itself, also when the app is not on the screen
    switch("slow", "6000"); d.sh("svc wifi enable"); check("it starts by itself", wait_for(lambda: any("Sen" in t and "MB" in t for t in d.texts()), 30)); time.sleep(.5); d.sh("input keyevent 3"); time.sleep(1.5)
    note = d.sh("dumpsys notification --noredact | grep -A30 'pkg=app.notetaking.personal.dev' | grep 'android.title'"); check("a notification says so: " + note.strip()[-60:], "Sending" in note or "MB" in note); d.shot("phone-6")
    job = d.sh(f"dumpsys jobscheduler | grep -c 'JOB.*{P}'"); check("Android knows the transfer as wanted by the user", job.strip().splitlines()[-1] != "0"); check("the recording arrives while the app is in the background", wait_for(lambda: big in cloud(), 60)); switch("slow")
    check("the notification goes away", wait_for(lambda: "Sending" not in d.sh(f"dumpsys notification --noredact | grep -A30 'pkg={P}' | grep 'android.title'"), 25))

    # ---- a quiz begins here and goes on on the laptop
    d.start(2, fresh=False); run(":app:desktop:drive", f"-Pfake=http://127.0.0.1:{PORT}"); d.swipe(540, 1900, 540, 500, 250, wait=.6); d.swipe(540, 1900, 540, 500, 250, wait=.6); d.shot("phone-7"); d.tap("Start", wait=1.5); check("the quiz is open", has("Question 1 of 11")); d.shot("phone-8"); turn(True); d.shot("phone-9"); turn(False)
    d.tap("Close the quiz", wait=1); "Close" in d.texts() and d.tap("Close", wait=.5)
    d.tap("Sync lecture", wait=2); has("Synced", 15); l = Laptop(); time.sleep(3)
    if "Use it offline" in l.names(): l.tap("Use it offline", 1)
    if not wait_for(lambda: any("Lecture 1 Addition" in x for x in l.names()), 6): l.tap("Sync all", 2)
    check("the laptop has the lecture", wait_for(lambda: any("Lecture 1 Addition" in x for x in l.names()), 30)); l.shot("phone-l1")

    # ---- notes, the pen, PDFs, a large font
    d.tap("Back to Home", wait=1); d.tap("Folders", wait=.8); d.shot("phone-10"); d.tap("New", wait=.6); d.tap("Note", wait=1); d.type("On the phone"); d.tap("Create note", wait=2)
    if "Got it" in d.texts(): d.tap("Got it", wait=.4)
    d.pen(loops(200, 900, 40, 40, 9)); time.sleep(.6); d.shot("phone-11"); check("all tools are there", "More" in d.texts()); d.tap("More", wait=.6); check("and the others behind the three dots", has("Slides", 4)); d.shot("phone-12"); d.key(4)
    d.tap("Text box", wait=.4); d.tap_at(400, 1500, 1.2); d.type("typed on the phone"); time.sleep(.8); d.shot("phone-13"); d.key(4); turn(True); d.shot("phone-14"); turn(False)
    d.sh("settings put system font_scale 1.5"); time.sleep(1.5); d.tap("Home", wait=1); d.shot("phone-15"); d.sh("settings put system font_scale 1.0"); time.sleep(1)

    # ---- the backup
    d.tap("Settings", wait=1) if "Settings" in d.texts() else (d.tap("Folders", wait=.6), d.tap("Settings", wait=1)); d.sh("input keyevent 3"); time.sleep(1); d.start(2.5, fresh=False); check("a backup is in OneDrive", wait_for(lambda: "v1/backups/" in cloud() and ".json" in cloud().split("v1/backups/", 1)[1], 60))
    for _ in range(3):
        if "Restore a backup" in d.texts(): break
        d.swipe(540, 1800, 540, 900, 250, wait=.5)
    d.tap("Restore a backup", wait=2); check("it can be chosen", has("Restore", 10)); d.shot("phone-16")
    # The backup is from the first minute, so going back to it puts everything into the bin, on the laptop too. "Undo" brings it back.
    l.tap("Sync all", 2); check("the laptop has the note of the phone", wait_for(lambda: any("On the phone" in x for x in l.names()), 30)); d.tap("Restore", wait=1, nth=-1); d.shot("phone-17"); d.tap("Restore", wait=1, nth=-1); check("restored", has("The backup is restored", 60)); d.shot("phone-18")
    l.tap("Sync all", 2); check("the laptop went back too", wait_for(lambda: not any("On the phone" in x for x in l.names()), 30)); l.shot("phone-l2"); d.tap("Restore a backup", wait=2); check("the state from before is in the list", has("Before a restore", 10)); d.tap("Restore", wait=1, nth=0); d.tap("Restore", wait=1, nth=-1); check("and forward again", has("The backup is restored", 60)); l.tap("Sync all", 3); check("on the laptop too", wait_for(lambda: any("On the phone" in x for x in l.names()), 30))
    check("no quick sync on the phone", "Paired devices" not in d.texts())
    print("crashes:", d.crashes()); check("no crash", not d.crashes())
finally:
    d.sh("svc wifi enable", "wm size reset", "wm density reset", "settings put system font_scale 1.0", "settings put system user_rotation 0")
    for w in ("FakeCloud", "desktop.Driver"): kill(w)
print("OK" if not bad else f"{len(bad)} BAD: {bad}")
