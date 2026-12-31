"""Stage 5 on the tablet: importing a PDF, choosing slides, writing on one, exporting."""
from droid import *
import glob
d = Droid("app.notetaking.personal.dev", "app.notetaking.android.MainActivity")
print(d.install("app/android/build/outputs/apk/fast/android-fast.apk")); d.sh("pm clear app.notetaking.personal.dev"); pdf = sys.argv[1] if len(sys.argv) > 1 else "build/sample.pdf"
d.adb("push", os.path.join(ROOT, pdf), "/sdcard/Download/Slides.pdf"); d.sh("am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/Slides.pdf"); print("start", d.first(2))
d.tap("New"); d.tap("Lecture"); d.type("Lecture 3"); d.tap("Create lecture", wait=1); d.tap("PDF"); d.tap("Choose a PDF", wait=2.5); d.shot("s1")
if any("Slides.pdf" in t for t in d.texts()): d.tap("Slides.pdf", wait=2.5)  # exactly, because the button next to it is called "Preview the file Slides.pdf"
d.shot("s2"); d.tap("Note"); d.type("Eigenvalues"); d.tap("Slides", nth=-1); d.tap("Create note", wait=2); d.tap("Add slide 2", wait=2); d.shot("s3")
VirtualPen(d).line(loops(700, 600), .35).away().run(); time.sleep(.4); d.tap("Close"); d.shot("s4"); d.tap("Export as PDF"); d.shot("s5"); d.tap("Export PDF", wait=4); d.shot("s6")
print(d.crashes()); sheet(*[f"s{i}.png:0,0,2800,1752:0.28" for i in range(1, 7)])
# A quick finger swipe that starts on a handle scrolls; after holding it resizes.
b = d.find("Move the bottom edge of the page. Drag, or use the arrow keys") if any("bottom edge" in t for t in d.texts()) else None
print("handle at", b)
