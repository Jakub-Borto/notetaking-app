#!/bin/bash
# Runs the tests of one module and prints failures in full.  Usage: scripts/t.sh :ui:screens [test filter]
cd "$(dirname "$0")/.."; D="${1#:}"; D="${D//://}"; rm -rf "$D/build/test-results"
OUT=$(LINES_MAX=40 timeout ${SECONDS_MAX:-400} scripts/g.sh "$1:jvmTest" ${2:+--tests "$2"}); [ $? = 124 ] && { echo "STOPPED: took too long, nothing is proven"; exit 1; }
if [ ! -d "$D/build/test-results/jvmTest" ]; then echo "NOT RUN:"; echo "$OUT"; exit 1; fi
python scripts/fails.py "$D" ${CHARS:-600}
