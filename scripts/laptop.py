"""Uses the Windows app that was started with `gradlew :app:desktop:drive`, like a person would."""
import os, socket, time
SHOTS = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "tools", "downloads", "shots"))
class Laptop:
    def __init__(self, port=8790, wait=60):
        end = time.time() + wait
        while True:
            try: self.s = socket.create_connection(("127.0.0.1", port)); break
            except OSError:
                if time.time() > end: raise
                time.sleep(.5)
        self.f = self.s.makefile("rw", encoding="utf8", newline="\n")
    def do(self, *lines):
        out = []
        for l in lines:
            self.f.write(l + "\n"); self.f.flush(); text = []
            while (r := self.f.readline().rstrip("\r\n")) != ".": text.append(r)
            t = "\n".join(text); out.append(t)
            if t.startswith("error"): raise AssertionError(f"{l}: {t}")
        return out[-1]
    def tap(self, label, wait=.4, tries=12):
        # The labels for screen readers follow the picture a moment later.
        for i in range(tries):
            try: self.do("tap " + label); break
            except AssertionError:
                if i == tries - 1: raise
                time.sleep(.25)
        time.sleep(wait)
    def shot(self, name):
        import subprocess; subprocess.run(["powershell", "-NoProfile", "-ExecutionPolicy", "Bypass", "-File", os.path.join(os.path.dirname(os.path.abspath(__file__)), "window.ps1"), "java", os.path.join(SHOTS, name + ".png")], check=True, stdout=subprocess.DEVNULL)
    def names(self): return self.do("names").split("|")
