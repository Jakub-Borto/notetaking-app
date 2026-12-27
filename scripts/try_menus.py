"""Clicks through the menus of the tablet app like a person."""
from droid import *
d = Droid("app.notetaking.personal.dev", "app.notetaking.android.MainActivity")
print(d.install("app/android/build/outputs/apk/fast/android-fast.apk")); d.sh("pm clear app.notetaking.personal.dev"); print("start", d.start(2), "ms"); d.shot("a1")
d.tap("New folder"); d.type("Physics"); d.tap("Green"); d.tap("Create folder", wait=1); d.tap("Physics", wait=1); d.tap("New lecture"); d.type("Lecture 1"); d.tap("Create lecture", wait=1); d.shot("a2")
d.tap("Note"); d.type("Newton"); d.tap("Create note", wait=1.5); d.pen(loops(900, 600)); d.pen(loops(900, 900)); time.sleep(.5); d.shot("a3")
d.tap("Back to Lecture 1", wait=1); d.shot("a4"); d.tap("Home", wait=2); d.shot("a5"); d.tap("Settings"); d.tap("Test", wait=1); d.shot("err"); print(max(d.texts(), key=len)[:700]); d.tap("Close"); d.stop(); print("second start", d.start(2), "ms"); d.shot("a6")
print(d.crashes()); sheet(*[f"a{i}.png:0,0,2800,1752:0.285" for i in (3, 5, 6)], "err.png:0,0,2800,1752:0.285")
