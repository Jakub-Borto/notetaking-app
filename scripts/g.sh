#!/bin/bash
# Short Gradle output: only errors, failed tests and the result.  Usage: scripts/g.sh <tasks>
. "$(dirname "$0")/env.sh"; cd "$ROOT"
./gradlew "$@" --continue --console=plain 2>&1 | grep -E "^e: |FAILED|^BUILD|AssertionError|Exception|Error:|expected|Expected|^    .*(at app\.notetaking|Test\.)|What went wrong|^> |^\* Where|line:|rules broken|must not|tests completed" | grep -vE "^> Task .*[a-z]$|^> (Run|Get)|> Configure project|UP-TO-DATE|NO-SOURCE|FROM-CACHE|SKIPPED" | cut -c1-420 | head -${LINES_MAX:-60}
