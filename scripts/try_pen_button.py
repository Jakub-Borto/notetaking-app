"""The eraser circle while hovering, pressure, and the side button of the pen, with a virtual stylus."""
from droid import *
d = Droid("app.notetaking.pentest", ".PenTestActivity"); print(d.install("app/pentest/build/outputs/apk/release/pentest-release.apk"), d.start())
wave = [(700 + i * 5, 500 + 60 * math.sin(i * .12)) for i in range(240)]
print(VirtualPen(d).hover(700, 500).line(wave, lambda t: .08 + .8 * t).line([(700 + i * 5, 700) for i in range(240)], .3).away().run())
d.shot("p1")
print(VirtualPen(d).hover(900, 600).button(True).hover(1000, 600).run(shot="p2"))                        # button held, hovering
print(VirtualPen(d).hover(1000, 400).button(True).line([(1000, 420 + i * 5) for i in range(80)], .3, lift=False).run(shot="p3"))
d.shot("p4"); d.tap("Eraser"); print(VirtualPen(d).hover(1500, 600).hover(1510, 610).run(shot="p5"))
print(d.crashes()); sheet(*[f"p{i}.png:450,300,1500,600:0.53" for i in range(1, 6)])
