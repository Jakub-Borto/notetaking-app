"""Writes the license page of the app from the metadata that the libraries publish.
Usage: python scripts/gen-licenses.py (needs the internet for the license texts)"""
import glob, os, re, subprocess, urllib.request, xml.etree.ElementTree as E
ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..")); CACHE = os.path.join(ROOT, "tools/gradle-home/caches/modules-2/files-2.1")
out = subprocess.run(["bash", "-c", ". scripts/env.sh; ./gradlew -q --no-configuration-cache :app:desktop:listLibraries :app:android:listLibraries"], cwd=ROOT, capture_output=True, text=True); libs = sorted({l[4:].strip() for l in out.stdout.splitlines() if l.startswith("LIB ")})
if not libs: raise SystemExit("No libraries found:\n" + out.stderr[-2000:])
def pom(g, a, v):
    f = glob.glob(f"{CACHE}/{g}/{a}/{v}/*/{a}-{v}.pom")
    if f: return E.parse(f[0]).getroot()
    for base in ("https://repo1.maven.org/maven2", "https://dl.google.com/android/maven2"):
        try: return E.fromstring(urllib.request.urlopen(f"{base}/{g.replace('.', '/')}/{a}/{v}/{a}-{v}.pom", timeout=20).read())
        except Exception: continue
def text(e, path): n = e.find("/".join("{*}" + p for p in path.split("/"))); return n.text.strip() if n is not None and n.text else ""
def licenses(g, a, v, depth=0):
    r = pom(g, a, v)
    if r is None: return []
    l = [text(x, "name") or text(x, "url") for x in r.iterfind("{*}licenses/{*}license")]
    p = r.find("{*}parent")
    return l or (licenses(text(p, "groupId"), text(p, "artifactId"), text(p, "version"), depth + 1) if p is not None and depth < 5 else [])
def short(n):
    m = n.lower()
    if "cpe" in m or "classpath" in m or "gplv2+ce" in m: return "GPL-2.0-with-classpath-exception"
    if "apache" in m: return "Apache-2.0"
    if "mit" in m.split() or "mit license" in m or m == "mit": return "MIT"
    if "bsd" in m and "2" in m: return "BSD-2-Clause"
    if "bsd" in m: return "BSD-3-Clause"
    if "lgpl" in m or "lesser" in m: return "LGPL-2.1-or-later"
    if "cc0" in m or "public domain" in m: return "Public domain"
    return n
groups = {}
for l in libs:
    g, a, v = l.split(":"); names = [short(n) for n in licenses(g, a, v)]
    # Where the author offers a choice, the simplest one is used.
    pick = next((n for n in ("Apache-2.0", "MIT", "BSD-3-Clause", "BSD-2-Clause", "Public domain") if n in names), names[0] if names else "UNKNOWN")
    groups.setdefault(pick, {}).setdefault(g, []).append(f"{a} {v}")
# Libraries whose metadata names no license, or one without a common name. Checked by hand.
BY_HAND = {"com.microsoft.device.display": "MIT"}
for g in [g for g in groups.get("UNKNOWN", {}) if g in BY_HAND]: groups.setdefault(BY_HAND[g], {})[g] = groups["UNKNOWN"].pop(g)
if not groups.get("UNKNOWN", 1): del groups["UNKNOWN"]
LINKS = {"Android Software Development Kit License": "https://developer.android.com/studio/terms.html", "Bouncy Castle Licence": "https://www.bouncycastle.org/licence.html"}
unknown = groups.get("UNKNOWN", {}); print({k: sum(map(len, v.values())) for k, v in groups.items()}); print("unknown:", unknown)
def spdx(i): return urllib.request.urlopen(f"https://raw.githubusercontent.com/spdx/license-list-data/main/text/{i}.txt", timeout=30).read().decode()
parts = ["This app is made with the work of many people. Thank you."]
for lic in sorted(groups):
    parts.append(f"== {lic} ==\n\n" + "\n".join(f"{g}: {', '.join(sorted(a))}" for g, a in sorted(groups[lic].items())))
for lic in sorted(groups):
    if lic in LINKS: parts.append(f"== Text of {lic} ==\n\n{LINKS[lic]}"); continue
    ids = {"GPL-2.0-with-classpath-exception": ["GPL-2.0-only", "Classpath-exception-2.0"], "LGPL-2.1-or-later": ["LGPL-2.1-or-later"]}.get(lic, [lic])
    for i in ids:
        try: parts.append(f"== Text of {i} ==\n\n" + spdx(i).strip())
        except Exception as e: print("no text for", i, e)
p = os.path.join(ROOT, "ui/design/src/commonMain/composeResources/files/licenses/libraries.txt"); open(p, "w", encoding="utf8", newline="\n").write("\n\n\n".join(parts) + "\n"); print(len(libs), "libraries,", os.path.getsize(p), "bytes")
