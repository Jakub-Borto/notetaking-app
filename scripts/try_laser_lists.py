"""The laser pointer and lists on the tablet."""
from droid import *
d = Droid("app.notetaking.personal.dev", "app.notetaking.android.MainActivity"); print(d.install("app/android/build/outputs/apk/fast/android-fast.apk"))
d.sh("pm clear app.notetaking.personal.dev"); print("start", d.first(2), "ms"); d.tap("New"); d.tap("Note"); d.type("Lists"); d.tap("Create note", wait=1.5)
VirtualPen(d).line(loops(800, 500), .35).away().run(); d.tap("Laser pointer: disappears by itself")
# Two lines with a break of a second: the first one must light up again. Pictures while the second is drawn, while fading and afterwards.
p = VirtualPen(d).line(loops(800, 800), .35); p.wait(2300); p.line(loops(1500, 800), .35, lift=False).run(shot="l1")
p = VirtualPen(d); p.line([(2000, 830)], .35).away().run(); time.sleep(1.2); d.shot("l2"); time.sleep(4); d.shot("l3")
d.tap("Text box"); d.tap_at(900, 700, wait=1); d.sh("input text '-'", "input keyevent 62", "input text 'first'", "input keyevent 66", "input keyevent 61", "input text 'deeper'", "input keyevent 66", "input text 'more'", "input keyevent 66", "input keyevent 66", "input text 'back'"); time.sleep(1); d.shot("l4")
d.tap("Lists and levels"); d.tap("Numbers"); d.tap("One level deeper"); d.shot("l5"); d.type(" ok"); time.sleep(.6); d.tap("Black pen", wait=1); d.shot("l6"); print("saved:", "Saved on this device" in d.texts()); print(d.crashes()); print(sheet(*[f"l{i}.png:500,0,1800,1300:0.42" for i in range(1, 7)]))
