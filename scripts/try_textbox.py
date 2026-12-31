"""A text box in the tablet app: typing, then its size and its place with a finger and with the pen (TXT-5). Needs a running emulator and assembleFast."""
from droid import *
P = "app.notetaking.personal.dev"; d = Droid(P, "app.notetaking.android.MainActivity", sys.argv[1] if len(sys.argv) > 1 else None); bad = []
def check(what, ok): print("ok  " if ok else "BAD ", what); None if ok else bad.append(what)
def field(): b = [n for n in d.tree() if "EditText" in (n.get("class") or "")]; return d.bounds(b[-1]) if b else None
def drag(x0, y0, x1, y1, pen):
    if pen: VirtualPen(d).line([(x0 + (x1 - x0) * i / 30, y0 + (y1 - y0) * i / 30) for i in range(31)], .4, 12).away().run()
    else: d.swipe(x0, y0, x1, y1, 500)
    time.sleep(1.2)
# An older version cannot be installed over a newer one, for example from another branch.
d.adb("uninstall", P); print(d.install("app/android/build/outputs/apk/fast/android-fast.apk")); d.adb("logcat", "-c"); d.first(3); d.tap("New", wait=.6); d.tap("Note", wait=.8); d.type("Boxes"); d.tap("Create note", wait=2)
if "Got it" in d.texts(): d.tap("Got it")
d.tap("Snapping is on", wait=.6) if "Snapping is on" in d.texts() else None
d.tap("Text box", wait=.6); d.tap("Got it") if "Got it" in d.texts() else None; d.tap_at(900, 520, 1.5); d.type("Some words that need more than one line"); time.sleep(1); d.shot("tb-1"); a = field(); print("open", a)
for pen in (False, True):
    who = "pen" if pen else "finger"; a = field(); x, y = d.center("Move the text box"); drag(x, y, x + 160, y + 30, pen); b = field(); print(who, a, b); check(f"moved with the {who}", b and abs(b[0] - a[0] - 160) < 40 and abs(b[1] - a[1] - 30) < 40)
    a = b; drag(a[2] + 8, (a[1] + a[3]) // 2, a[2] - 112, (a[1] + a[3]) // 2, pen); b = field(); print(who, a, b); check(f"narrower with the {who}", b and abs(b[2] - a[2] + 120) < 50 and abs(b[0] - a[0]) < 6 and b[3] >= a[3])
    a = b; drag((a[0] + a[2]) // 2, a[3] + 8, (a[0] + a[2]) // 2, a[3] + 68, pen); b = field(); print(who, a, b); check(f"taller with the {who}", b and abs(b[3] - a[3] - 60) < 45 and abs(b[1] - a[1]) < 6); d.shot(f"tb-{who}")
d.type("!"); time.sleep(1); check("still typing", any("line!" in t for t in d.texts())); d.key(4); d.shot("tb-end")
# With "Snap" on, a crooked line that is held still becomes level (OBJ-7).
d.tap("Black pen", wait=1); d.tap("Got it") if "Got it" in d.texts() else None; d.tap("Snapping is off", wait=2.5) if "Snapping is off" in d.texts() else None
VirtualPen(d).line([(800 + i * 25, 1200 + i) for i in range(41)], .4, 10, lift=False).wait(1200).line([(1800, 1240)], .4, 10).away().run(); time.sleep(1.5); d.shot("tb-line")
print("crashes:", d.crashes()); print("OK" if not bad else f"BAD: {bad}")
