#!/bin/bash
# Repeats one history of ChaosTest and prints the first run that loses something.  Usage: scripts/chaos_seed.sh everything:135x200 [file for the trace]
cd "$(dirname "$0")/.."; rm -rf data/onedrive/build/test-results
SEED=$1 LINES_MAX=5 timeout 250 scripts/g.sh :data:onedrive:jvmTest --tests "*ChaosTest*lost devices lose nothing*" --rerun > /dev/null 2>&1
python - "${2:-/dev/null}" <<'P'
import glob, html, sys
f = glob.glob('data/onedrive/build/test-results/jvmTest/*ChaosTest*.xml')
if not f: print("It did not compile or took too long"); sys.exit(1)
t = open(f[0], encoding='utf-8').read(); i = t.find('<system-out>'); o = html.unescape(t[i:t.find('</system-out>')]); open(sys.argv[1], 'w', encoding='utf-8').write(o); print(o.split('\n')[0][:200] if 'FAILED' in o[:40] else 'nothing lost', len(o))
P
