"""Records the screen while writing many short strokes, and checks every frame: a stroke that is there must stay there."""
import glob, sys
from droid import *
FF = glob.glob(os.path.join(ROOT, "tools/py/imageio_ffmpeg/binaries/ffmpeg*"))[0]
full = "--full" in sys.argv
d = Droid("app.notetaking.pentest", ".PenTestActivity"); print(d.install(next((a for a in sys.argv[1:] if a.endswith(".apk")), "app/pentest/build/outputs/apk/release/pentest-release.apk")), d.start(2))
if full: d.tap("Fill page", wait=2.5)
# The emulator records itself, faster than Android's own recorder can.
f = os.path.join(SHOTS, "r.webm")
if os.path.exists(f): os.remove(f)
print(d.adb("emu", "screenrecord", "start", "--fps", "60", "--bit-rate", "25M", "--size", "1400x876", f).strip()); time.sleep(1.5)
p = VirtualPen(d); probes = []
for k in range(48):
    x, y = 660 + (k % 8) * 190, 300 + (k // 8) * 190
    # A thick blob, so that single pixels are clearly ink. Different pauses hit different moments of the handover.
    p.line([(x + i * 4, y + 25 * math.sin(i * .5)) for i in range(26)], .9, 4).wait(90 + (k * 13) % 110); probes.append((x + 52, y))
p.away().run(); time.sleep(1); d.adb("emu", "screenrecord", "stop"); time.sleep(3)
W, H = 1400, 876
raw = subprocess.run([FF, "-v", "error", "-i", f, "-fps_mode", "passthrough", "-vf", f"scale={W}:{H}", "-pix_fmt", "gray", "-f", "rawvideo", "-"], capture_output=True).stdout
frames = [raw[i:i + W * H] for i in range(0, len(raw) - W * H + 1, W * H)]
def ink(fr, x, y):  # the darkest pixel sum along the stroke
    x //= 2; y //= 2; return sum(255 - fr[yy * W + xx] for yy in range(y - 14, y + 15, 2) for xx in range(x - 24, x + 25, 3))
bad = seen = 0
for k, (x, y) in enumerate(probes):
    v = [ink(fr, x, y) for fr in frames]; end = v[-1]; start = v[0]
    if end - start < 200: continue
    seen += 1; full_at = next(i for i, a in enumerate(v) if a > start + .9 * (end - start))
    low = [i for i in range(full_at, len(v)) if v[i] < start + .75 * (end - start)]
    if low: bad += 1; print("stroke", k, "disappeared in frames", low[:5], "of", len(v))
print(f"{len(frames)} frames, {seen} strokes checked, {bad} flickered"); print(d.crashes())
