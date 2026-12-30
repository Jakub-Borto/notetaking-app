#!/bin/bash
# Writes update.json and its signature for the files of a release.
# Usage: release-info.sh <folder with the files> <version> <build> <file with the notes> <private key, PEM>
set -euo pipefail
# The format of the database: one more than there are changes of it.
SCHEMA=$(($(find "$(dirname "$0")/../data/storage/src/commonMain/sqldelight" -name "*.sqm" | wc -l) + 1))
cd "$1"; V=$2; B=$3; NOTES=$4; KEY=$5
item() { local f; f=$(ls | grep -E "$1" | head -1 || true); [ -n "$f" ] && printf ',"%s":{"file":"%s","size":%s,"sha256":"%s"}' "$2" "$f" "$(wc -c < "$f" | tr -d ' ')" "$(sha256sum "$f" | cut -d' ' -f1)" || true; }
# The notes become one JSON string.
TEXT=$(sed -e 's/\\/\\\\/g' -e 's/"/\\"/g' -e 's/\t/ /g' "$NOTES" | tr -d '\r' | awk '{printf "%s\\n", $0}')
printf '{"version":"%s","build":%s,"schema":%s,"notes":"%s"%s%s}' "$V" "$B" "$SCHEMA" "$TEXT" "$(item '\.zip$' windows)" "$(item '\.apk$' android)" > update.json
openssl dgst -sha256 -sign "$KEY" -out update.json.sig update.json
echo "Signed update information for $V (build $B)"
