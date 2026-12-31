"""Typing an answer in a quiz with the keyboard of the tablet, in both directions, and killing the app in the middle. After try_questions.py."""
from droid import *
P = "app.notetaking.personal.dev"; d = Droid(P, "app.notetaking.android.MainActivity")
def shown(): return "mInputShown=true" in d.sh("dumpsys input_method | grep mInputShown")
def find_open():
    if not any(x.startswith("Open question") for x in d.texts()): d.tap("Start", wait=1.5, nth=0)
    assert any(x.startswith("Open question") for x in d.texts()), d.texts()
def pick(name):
    time.sleep(2)
    if not any(name in t for t in d.texts()): d.tap("Show roots", wait=1); d.tap("Downloads", wait=1.5)
    d.tap(name, wait=2.5)
# A lecture with one open question and nothing else.
import json, tempfile, zipfile
with tempfile.TemporaryDirectory() as t:
    z = os.path.join(t, "Open.zip")
    with zipfile.ZipFile(z, "w") as f: f.writestr("questions.json", json.dumps({"format": 1, "lecture": "L", "items": [{"id": "1", "type": "open", "topic": "T", "question": "Why is 1 + 2 the same as 2 + 1?", "answer": "The order does not matter.", "points": [{"text": "The order", "score": 1}], "sources": []}]}))
    d.adb("push", z, "/sdcard/Download/Open.zip"); d.sh("am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/Open.zip")
NAME = "Typing"
d.sh("settings put secure show_ime_with_hard_keyboard 1", "settings put system accelerometer_rotation 0", "settings put system user_rotation 0"); d.start(3)
d.tap("New", wait=.6); d.tap("Lecture", wait=.8); d.type(NAME); d.tap("Create lecture", wait=1.5); d.tap("Import", wait=0, nth=1); pick("Open.zip"); d.tap("Add 1 question", wait=1.5)
find_open(); b = d.bounds([n for n in d.tree() if "EditText" in (n.get("class") or "")][-1]); d.tap_at((b[0] + b[2]) // 2, (b[1] + b[3]) // 2, 1.5); print("keyboard:", shown()); d.type("Half an ans"); d.shot("kb-1"); print("button at", d.find("Check answer"))
d.sh("settings put system user_rotation 1"); time.sleep(2.5); d.shot("kb-2"); print("after turning:", [t for t in d.texts() if "Half" in t]); time.sleep(1)
d.sh(f"kill -9 $(pidof {P})"); time.sleep(1); d.start(3); print("after the kill:", d.texts()[:6])
if "Start" not in d.texts(): d.tap(NAME, wait=1.5)
find_open(); d.shot("kb-3"); ok = any("Half an ans" in t for t in d.texts()); print("what was typed is there again:", ok); d.sh("settings put system user_rotation 0"); print("crashes:", d.crashes()); print("OK" if ok else "BAD")
