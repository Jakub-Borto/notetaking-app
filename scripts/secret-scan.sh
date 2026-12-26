#!/bin/bash
# Blocks keys, client IDs, email addresses and local paths before they reach the public repository.
#   scripts/secret-scan.sh          staged files (pre-commit hook)
#   scripts/secret-scan.sh --all    every tracked file (before a push, and in GitHub Actions)
# Personal words (name, email) are read from secrets/private-terms.txt, one per line. That file is never committed.
cd "$(git rev-parse --show-toplevel)" || exit 2
if [ "$1" = "--all" ]; then list() { git ls-files -z; }; show() { cat -- "$1"; }
else list() { git diff --cached --name-only --diff-filter=ACMR -z; }; show() { git show ":$1"; }; fi
bad=0
found() { echo "BLOCKED  $1: $2"; bad=1; }
rules=(
  "private key|-----BEGIN [A-Z ]*PRIVATE KEY"
  "GUID, maybe a client ID|\b[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}\b"
  "access token|eyJ[A-Za-z0-9_-]{20,}\.[A-Za-z0-9_-]{10,}|gh[pousr]_[A-Za-z0-9]{30,}|github_pat_[A-Za-z0-9_]{30,}|AKIA[0-9A-Z]{16}"
  "email address|[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+\.(com|pl|org|net|eu|de|io|me)\b"
  "local folder path|[A-Za-z]:[\\\\/]+Users[\\\\/]+[A-Za-z0-9]+|/c/Users/[A-Za-z0-9]+|/home/[a-z]+/"
  "password in a file|(storePassword|keyPassword|client_secret)[\"' ]*[=:] *[\"'][^\"'\$]{4,}"
)
# Made-up values that tests and documents may contain.
allowed='00000000-0000-0000-0000-|11111111-2222-3333-4444-|example\.(com|org)|noreply@|users\.noreply\.github\.com|/home/someone/|Users[\\/]+someone'
while IFS= read -r -d '' f; do
  case "$f" in *.keystore|*.jks|*.p12|*.pem|secrets/*|local.properties) found "$f" "this kind of file must stay on the computer"; continue;; esac
  case "$f" in *.png|*.jpg|*.ttf|*.jar|*.pdf|*.ico|*.db|*.m4a|*.bin|scripts/secret-scan.sh|gradlew|gradlew.bat) continue;; esac
  text=$(show "$f" | cut -c1-20000)
  for r in "${rules[@]}"; do
    hit=$(grep -nEo -e "${r#*|}" <<<"$text" | grep -vE "$allowed" | head -3 | cut -c1-60)
    [ -n "$hit" ] && found "$f" "${r%%|*} (line ${hit%%:*})"
  done
  if [ -f secrets/private-terms.txt ]; then
    hit=$(grep -niFo -f <(grep -v '^$' secrets/private-terms.txt | tr -d '\r') <<<"$text" | head -1)
    [ -n "$hit" ] && found "$f" "a word from secrets/private-terms.txt (line ${hit%%:*})"
  fi
done < <(list)
[ $bad = 0 ] && echo "Secret scan: nothing private found."
exit $bad
