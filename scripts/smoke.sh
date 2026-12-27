#!/bin/bash
# Checks the finished Windows folder with its own Java. Usage: smoke.sh <app folder> <a PDF> <an M4A file>
set -e; cd "$(dirname "$0")/.."; . scripts/env.sh; W=tools/downloads/smoke; rm -rf $W; mkdir -p $W/tmp
V=$(ls -d "$1"/versions/*/ | tail -1); CP=$(ls "$V"app/*.jar | while read j; do cygpath -w "$j"; done | paste -sd';')
javac -cp "$CP" -d $W scripts/Smoke.java; "${V}runtime/bin/java.exe" -XX:-UsePerfData -cp "$(cygpath -w $W);$CP" Smoke "$(cygpath -m $PWD/$W/tmp)" "$(cygpath -m "$2")" "$(cygpath -m "$3")" 2>&1 | grep -v SLF4J
