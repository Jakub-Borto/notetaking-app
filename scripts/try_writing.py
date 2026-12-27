"""Stage 4 on the tablet: every writing tool, with a virtual pen and fingers."""
from droid import *
d = Droid("app.notetaking.personal.dev", "app.notetaking.android.MainActivity")
print(d.install("app/android/build/outputs/apk/fast/android-fast.apk")); d.sh("pm clear app.notetaking.personal.dev"); print("start", d.start(2), "ms")
d.tap("New"); d.tap("Note"); d.type("Eigenvalues"); d.tap("Custom size"); d.tap("Create note", wait=1.5)
def line(pts, hold=0): p = VirtualPen(d).line(pts, .35, lift=False); p.wait(hold); p.line([pts[-1]], .35); p.away().run()
line(loops(800, 500)); circle = [(1700 + 160 * math.cos(i * .1), 520 + 155 * math.sin(i * .1)) for i in range(62)]; line(circle, 900)
d.tap("Shapes"); d.tap("Arrow"); line([(800 + i * 8, 800 + i * .2) for i in range(60)]); d.tap("Cube"); line([(800 + i * 6, 950 + i * 5) for i in range(50)]); d.tap("Close"); d.shot("w1")
d.tap("Lasso: select, move, resize or copy"); line([(700, 380), (1300, 380), (1300, 640), (700, 640), (700, 390)] and [(700 + min(i, 30) * 20 if i < 60 else 1300 - min(i - 60, 30) * 20, 380 if i < 31 else 380 + (min(i, 60) - 30) * 9 if i < 61 else 650) for i in range(91)] + [(700, 650 - i * 9) for i in range(30)]); time.sleep(.3); d.shot("w2")
line([(1000 + i * 5, 520 + i * 8) for i in range(80)]); time.sleep(.5); d.shot("w3")
d.tap("Text box"); line([(1500, 1000), (1500, 1000)]); time.sleep(.8); d.type("Symmetric matrix"); time.sleep(.8); d.shot("w4"); d.tap("Black pen", wait=.6)
d.tap("Save"); d.tap("More"); d.tap("Version history", wait=.8); d.shot("w5"); d.tap("Close"); d.swipe(1400, 1400, 1400, 500, 300); d.shot("w6")
print(d.crashes()); sheet(*[f"w{i}.png:0,0,2800,1752:0.28" for i in range(1, 7)])
# Pulling up past the end adds a page of the same type. A finger press with the text tool opens a box.
for _ in range(3): d.swipe(1400, 1400, 1400, 300, 200)
d.sh("input touchscreen swipe 1400 1500 1400 500 900"); time.sleep(1.2); print([t for t in d.texts() if t.startswith("Page ")]); d.shot("w7")
d.tap("Text box"); d.sh("input tap 1000 700"); time.sleep(.8); d.type("By finger"); d.shot("w8"); d.key("BACK"); d.key("BACK"); print("still in the note:", "Eraser: removes only what you touch" in d.texts()); print(d.crashes()); sheet("w7.png:0,0,2800,1752:0.28", "w8.png:0,0,2800,1752:0.28")
