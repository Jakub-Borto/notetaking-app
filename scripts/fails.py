"""Prints the messages of failed tests in full. Usage: python scripts/fails.py [module path] [max characters]"""
import sys; sys.stdout.reconfigure(encoding="utf8", errors="replace")
import sys, glob, xml.etree.ElementTree as E
root = sys.argv[1] if len(sys.argv) > 1 else "."; limit = int(sys.argv[2]) if len(sys.argv) > 2 else 1800
total = 0
for f in glob.glob(root + "/**/build/test-results/**/*.xml", recursive=True):
    for c in E.parse(f).getroot().iter("testcase"):
        total += 1
        for x in c.findall("failure"): print("###", c.get("name"), "\n", (x.get("message") or "")[:limit], "\n")
print(total, "tests in total")
