#!/bin/bash
# Runs some screen tests and prints only why something failed.  Usage: scripts/ui.sh <test filter> [<test filter> ...]
cd "$(dirname "$0")/.."; F=(); for t in "$@"; do F+=(--tests "$t"); done; rm -rf ui/screens/build/test-results
LINES_MAX=12 timeout ${SECONDS_MAX:-240} scripts/g.sh :ui:screens:jvmTest "${F[@]}" > /tmp/ui.txt; [ $? = 124 ] && { echo "STOPPED: took too long"; . scripts/env.sh; for p in $(jps -l | grep GradleWorkerMain | cut -d' ' -f1); do jstack $p | grep "at app.notetaking" | head -5; taskkill //F //PID $p > /dev/null; done; exit 1; }
[ -d ui/screens/build/test-results/jvmTest ] || { cat /tmp/ui.txt; exit 1; }
PYTHONIOENCODING=utf-8 python scripts/fails.py ui/screens ${CHARS:-420} | grep -v "^ *at androidx"
