"""Prints the messages of failed tests in full.
Usage: python scripts/fails.py [module path] [max characters], or --github to write them as annotations of the workflow."""
import sys, glob, xml.etree.ElementTree as E
sys.stdout.reconfigure(encoding="utf8", errors="replace")
github = "--github" in sys.argv; args = [a for a in sys.argv[1:] if a != "--github" and not a.endswith(".log")]
root = args[0] if args else "."; limit = int(args[1]) if len(args) > 1 else 1800
total = 0
for f in glob.glob(root + "/**/build/test-results/**/*.xml", recursive=True):
    for c in E.parse(f).getroot().iter("testcase"):
        total += 1
        for x in c.findall("failure"):
            text = (x.get("message") or "")[:limit]; trace = "\n".join((x.text or "").splitlines()[1:9])
            # GitHub wants everything on one line.
            if github: print("::error title=" + c.get("name").replace(",", ";").replace(":", " ") + "::" + (text + "\n" + trace).replace("%", "%25").replace("\r", "").replace("\n", "%0A"))
            else: print("###", c.get("name"), "\n", text, "\n")
print(total, "tests in total")
# What Gradle itself says, for failures that are not a failed test.
for log in [a for a in sys.argv[1:] if a.endswith(".log")]:
    lines = open(log, encoding="utf8", errors="replace").read().splitlines()
    for i, l in enumerate(lines):
        if l.startswith("* What went wrong") or l.startswith("e: ") or "FAILED" in l and l.startswith("> Task"): print("::error title=Gradle::" + "%0A".join(lines[i:i + 8]).replace("::", ": :"))
