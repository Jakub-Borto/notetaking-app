"""The eraser circle, the side button of the pen, and the pressure slider, with a virtual stylus."""
from droid import *
d = Droid("app.notetaking.pentest", ".PenTestActivity"); print(d.install("app/pentest/build/outputs/apk/release/pentest-release.apk"), d.start())
for y in (500, 700, 900): VirtualPen(d).line([(700 + i * 5, y) for i in range(240)], .3).away().run()
# Press, erase the first line, let go while touching: the second line must be erased too. Then lift and draw: that is ink.
p = VirtualPen(d).hover(1000, 420).button(True).line([(1000, 440 + i * 5) for i in range(30)], .3, lift=False).button(False)
p.line([(1000, 590 + i * 5) for i in range(40)], .3).hover(1300, 600).line([(1300, 440 + i * 5) for i in range(70)], .3).away().run(); d.shot("p1")
# The button pressed in the middle of a line, and still held after lifting.
p = VirtualPen(d).hover(1500, 440).line([(1500, 440 + i * 5) for i in range(30)], .3, lift=False).button(True).line([(1500, 590 + i * 5) for i in range(40)], .3)
p.line([(1700, 840 + i * 5) for i in range(30)], .3).button(False).away().run(); d.shot("p2")
x0, y0, x1, y1 = d.find("How much pressure changes the thickness")
for i, (f, y) in enumerate([(0, 1050), (.25, 1150), (1, 1250)]):
    d.tap_at(int(x0 + 21 + f * (x1 - x0 - 42)), (y0 + y1) // 2); VirtualPen(d).line([(700 + i * 5, y) for i in range(240)], lambda t: .05 + .9 * t).away().run()
d.shot("p3"); print([t for t in d.texts() if "%" in t][:2], d.crashes()); sheet("p1.png:450,300,1500,700:0.53", "p2.png:450,300,1500,700:0.53", "p3.png:450,30,1500,1300:0.53")
