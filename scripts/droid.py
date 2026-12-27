"""Drives an app on the emulator by what is written on the buttons, like a person would.

    from droid import Droid
    d = Droid("app.notetaking.pentest", ".PenTestActivity"); d.start(); d.tap("Eraser"); d.pen([(700, 500), (1900, 520)]); d.shot("name")
"""
import math, os, re, subprocess, sys, time, xml.etree.ElementTree as E
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ADB = os.path.join(ROOT, "tools", "android-sdk", "platform-tools", "adb.exe" if os.name == "nt" else "adb")
SHOTS = os.path.join(ROOT, "tools", "downloads", "shots")

class Droid:
    def __init__(self, package, activity, serial=None):
        self.package, self.activity = package, activity
        self.base = [ADB] + (["-s", serial] if serial else [])
        os.makedirs(SHOTS, exist_ok=True)
    def adb(self, *a, input=None, binary=False):
        r = subprocess.run(self.base + list(a), input=input.encode() if input else None, capture_output=True, timeout=90)
        return r.stdout if binary else (r.stdout + r.stderr).decode(errors="replace")
    def sh(self, *lines): return self.adb("shell", input="\n".join(lines) + "\nexit\n")
    def install(self, apk): return self.adb("install", "-r", "-g", os.path.join(ROOT, apk)).strip().splitlines()[-1]
    def stop(self): self.sh(f"am force-stop {self.package}")
    def start(self, wait=1.5, fresh=True):
        if fresh: self.stop()
        self.adb("logcat", "-c")
        out = self.sh(f"am start -W -n {self.package}/{self.activity}")
        time.sleep(wait); m = re.search(r"TotalTime: (\d+)", out); return int(m.group(1)) if m else out
    def first(self, wait=3):
        """The first start after installing: the welcome is answered with "offline"."""
        r = self.start(wait); t = self.texts(); self.tap("Use it offline", wait=.8) if "Use it offline" in t else None; return r
    def tree(self):
        for _ in range(5):
            self.sh("uiautomator dump /data/local/tmp/ui.xml")
            x = self.adb("exec-out", "cat", "/data/local/tmp/ui.xml", binary=True)
            try: return list(E.fromstring(x).iter("node"))
            except E.ParseError: time.sleep(.3)
        raise SystemExit("The screen could not be read")
    @staticmethod
    def bounds(n): return tuple(map(int, re.findall(r"-?\d+", n.get("bounds"))))
    def texts(self): return [t for n in self.tree() for t in (n.get("text"), n.get("content-desc")) if t]
    def find(self, label, exact=True, nth=0):
        hit = [n for n in self.tree() if (label in (n.get("text"), n.get("content-desc")) if exact else label in (n.get("text") or "") + "|" + (n.get("content-desc") or ""))]
        if len(hit) <= nth: raise SystemExit(f"'{label}' is not on the screen. There is: {self.texts()}")
        return self.bounds(hit[nth])
    def center(self, label, **k): b = self.find(label, **k); return (b[0] + b[2]) // 2, (b[1] + b[3]) // 2
    def tap(self, label, wait=.4, **k): x, y = self.center(label, **k); self.sh(f"input tap {x} {y}"); time.sleep(wait)
    def tap_at(self, x, y, wait=.4): self.sh(f"input tap {x} {y}"); time.sleep(wait)
    def type(self, text): self.sh("input text '" + text.replace(" ", "%s").replace("'", "") + "'"); time.sleep(.3)
    def key(self, k): self.sh(f"input keyevent {k}"); time.sleep(.3)
    def events(self, points, source="stylus", up=True):
        out = [f"input {source} motionevent {'MOVE' if i else 'DOWN'} {x:.0f} {y:.0f}" for i, (x, y) in enumerate(points)]
        if up: out.append(f"input {source} motionevent UP {points[-1][0]:.0f} {points[-1][1]:.0f}")
        return out
    def pen(self, points, up=True): self.sh(*self.events(points, up=up))
    def lift(self, at): self.sh(f"input stylus motionevent UP {at[0]:.0f} {at[1]:.0f}")
    def swipe(self, x0, y0, x1, y1, ms=300, source="touchscreen", wait=.8): self.sh(f"input {source} swipe {x0} {y0} {x1} {y1} {ms}"); time.sleep(wait)
    def shot(self, name): 
        p = os.path.join(SHOTS, name + ".png"); open(p, "wb").write(self.adb("exec-out", "screencap", "-p", binary=True)); return p
    def crashes(self): return [l for l in self.adb("logcat", "-d").splitlines() if "FATAL" in l or ("AndroidRuntime" in l and " E " in l)][:15]

def loops(x, y, n=45, r=70, step=9): return [(x + i * step + r * math.cos(i * .35), y + r * math.sin(i * .35)) for i in range(n)]

def ps(script, *a):
    r = subprocess.run(["powershell.exe", "-NoProfile", "-ExecutionPolicy", "Bypass", "-File", os.path.join(ROOT, "scripts", script)] + [str(v) for v in a], capture_output=True, text=True, cwd=ROOT)
    return (r.stdout + r.stderr).strip()
def compare(a, b, x, y, w, h): return ps("compare.ps1", os.path.join(SHOTS, a + ".png"), os.path.join(SHOTS, b + ".png"), x, y, w, h)
def sheet(*parts): return ps("sheet.ps1", os.path.join(SHOTS, "sheet.png"), *["tools/downloads/shots/" + p for p in parts])

class VirtualPen:
    """A stylus as the system sees a real one: with pressure, hovering and the side button. Needs Android's `uinput` command."""
    def __init__(self, d, w=2800, h=1752):
        self.d = d; self.out = []
        info = lambda c, mx: {"code": c, "info": {"value": 0, "minimum": 0, "maximum": mx, "fuzz": 0, "flat": 0, "resolution": 10}}
        self.cmd(command="register", name="Test Pen", vid=0x18d1, pid=0x4001, bus="usb", configuration=[
            {"type": "UI_SET_EVBIT", "data": ["EV_KEY", "EV_ABS"]}, {"type": "UI_SET_KEYBIT", "data": ["BTN_TOOL_PEN", "BTN_TOUCH", "BTN_STYLUS"]},
            {"type": "UI_SET_ABSBIT", "data": ["ABS_X", "ABS_Y", "ABS_PRESSURE"]}, {"type": "UI_SET_PROPBIT", "data": ["INPUT_PROP_DIRECT"]}],
            abs_info=[info("ABS_X", w - 1), info("ABS_Y", h - 1), info("ABS_PRESSURE", 4095)])
        self.wait(700)
    def cmd(self, **k): import json; self.out.append(json.dumps(dict(id=1, **k)))
    def wait(self, ms):
        if ms > 0: self.cmd(command="delay", duration=int(ms))
        return self
    def _send(self, *e): self.cmd(command="inject", events=[v for x in e for v in x] + ["EV_SYN", "SYN_REPORT", 0])
    def _at(self, x, y, p): return [("EV_ABS", "ABS_X", int(x)), ("EV_ABS", "ABS_Y", int(y)), ("EV_ABS", "ABS_PRESSURE", int(p * 4095))]
    def hover(self, x, y): self._send(("EV_KEY", "BTN_TOOL_PEN", 1), ("EV_KEY", "BTN_TOUCH", 0), *self._at(x, y, 0)); return self.wait(12)
    def button(self, on): self._send(("EV_KEY", "BTN_STYLUS", 1 if on else 0)); return self.wait(12)
    def line(self, points, pressure=.4, ms=4, lift=True):
        f = pressure if callable(pressure) else (lambda t: pressure)
        for i, (x, y) in enumerate(points): self._send(*self._at(x, y, f(i / max(1, len(points) - 1))), ("EV_KEY", "BTN_TOOL_PEN", 1), ("EV_KEY", "BTN_TOUCH", 1)); self.wait(ms)
        if lift: self._send(("EV_KEY", "BTN_TOUCH", 0), ("EV_ABS", "ABS_PRESSURE", 0)); self.wait(30)
        return self
    def away(self): self._send(("EV_KEY", "BTN_TOOL_PEN", 0)); return self
    def run(self, hold=0, shot=None):
        """Plays everything. [shot]: takes a screenshot while the pen is still in its last position."""
        self.wait(int(hold * 1000) + (1500 if shot else 100))
        p = subprocess.Popen(self.d.base + ["shell", "uinput", "-"], stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        import json; delays = [json.loads(l) for l in self.out]; total = sum(c["duration"] for c in delays if c["command"] == "delay") / 1000
        p.stdin.write(("\n".join(self.out) + "\n").encode()); p.stdin.flush()
        if shot: time.sleep(max(0, total - 1.0)); self.d.shot(shot)
        p.stdin.close(); return p.communicate()[0].decode(errors="replace").strip()
