"""The changes after the first days of real use, on the tablet: shapes that follow the pen, text without a box, holding a finger to paste, lower bars."""
from droid import *
d = Droid("app.notetaking.personal.dev", "app.notetaking.android.MainActivity")
if "keep" not in sys.argv: print(d.install("app/android/build/outputs/apk/fast/android-fast.apk"))
d.sh("pm clear app.notetaking.personal.dev"); print("start", d.first(2), "ms")
d.tap("New"); d.tap("Note"); d.type("Comfort"); d.tap("Create note", wait=1.5)
way = lambda x0, y0, x1, y1, n=40: [(x0 + (x1 - x0) * i / n, y0 + (y1 - y0) * i / n) for i in range(n + 1)]
def held(drawn, then, shot=None):
    p = VirtualPen(d).line(drawn, .35, lift=False); p.wait(900); p.line(then, .35, lift=False)
    if shot: p.run(shot=shot); p = VirtualPen(d)
    p.line([then[-1]], .35).away().run(); time.sleep(.4)
held(way(800, 500, 1300, 700), way(1300, 700, 1500, 400) + way(1500, 400, 1400, 900)); d.shot("c1")
held(way(800, 1100, 1200, 1250), way(1200, 1250, 1406, 1130)); ring = [(1900 + 120 * math.cos(i * .1), 600 + 118 * math.sin(i * .1)) for i in range(62)]
held(ring, way(ring[-1][0], ring[-1][1], 2150, 700)); d.shot("c2")
d.tap("Text box"); d.tap_at(1000, 690, wait=.8); d.type("Text over a line"); time.sleep(.6); d.shot("c3"); d.tap("Black pen", wait=.8); d.shot("c4")
d.tap("Lasso: select, move, resize or copy"); VirtualPen(d).line([(1406 - i, 899 - 5 * i) for i in range(2)], .35).away().run(); time.sleep(.5)
print("selected:", "Copy" in d.texts()); d.tap("Copy", wait=2)
hold = lambda x, y: (d.sh(f"input touchscreen swipe {x} {y} {x} {y} 900"), time.sleep(.5))
hold(900, 1450); print("offered:", "Paste here" in d.texts()); d.shot("c5"); d.tap("Paste here", wait=1); d.shot("c6")
hold(1500, 1450); print("offered:", "Paste here" in d.texts()); d.swipe(1500, 1300, 1500, 1000, 300); print("gone after scrolling:", "Paste here" not in d.texts())
print("a quick press does not offer it:", (d.tap_at(1500, 1000), "Paste here" not in d.texts())[1]); print(d.crashes()); print(sheet(*[f"c{i}.png:0,0,2800,1752:0.3" for i in range(1, 7)]))
