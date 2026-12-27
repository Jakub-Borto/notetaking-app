#!/bin/bash
# Blocks keys, client IDs, email addresses and local paths before they reach the public repository.
# Checks everything that is tracked or staged. Runs before each commit and in GitHub Actions.
# Personal words (name, email) are read from secrets/private-terms.txt, one per line. That file is never committed.
cd "$(git rev-parse --show-toplevel)" || exit 2
bad=0
# Made-up values that tests and documents may contain.
allowed='00000000-0000-0000-0000-|11111111-2222-3333-4444-|example\.(com|org)|noreply@|users\.noreply\.github\.com|/home/someone/|Users[\\/]+someone'
skip=(':!scripts/secret-scan.sh' ':!gradlew' ':!gradlew.bat')
# A check that cannot run counts as a finding. It must never look like "nothing found".
broken() { echo "BLOCKED, this check could not run: $1"; bad=1; }
rule() {
  local all hits; all=$(git grep --cached -I -n -o -E -e "$2" -- . "${skip[@]}"); [ $? -gt 1 ] && broken "$1"
  hits=$(grep -vE "$allowed" <<<"$all" | cut -d: -f1,2 | sort -u | head -5)
  [ -n "$hits" ] && { echo "BLOCKED, $1:"; echo "$hits"; bad=1; }
}
rule "private key" '-----BEGIN [A-Z ]*PRIVATE KEY'
rule "GUID, maybe a client ID" '\b[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}\b'
rule "access token" 'eyJ[A-Za-z0-9_-]{20,}\.[A-Za-z0-9_-]{10,}|gh[pousr]_[A-Za-z0-9]{30,}|github_pat_[A-Za-z0-9_]{30,}|AKIA[0-9A-Z]{16}'
rule "email address" '[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+\.(com|pl|org|net|eu|de|io|me)\b'
rule "local folder path" '[A-Za-z]:[\\/]+Users[\\/]+[A-Za-z0-9]+|/c/Users/[A-Za-z0-9]+|/home/[a-z]+/'
# Databases and other files that are not text can hold paths too, as the program saw them.
hits=$(git grep --cached -a -l -i -E -e '[\\/]users[\\/]+[a-z0-9._-]+[\\/]+(appdata|desktop|documents|downloads|onedrive)' -- . "${skip[@]}" ':!scripts/secret-scan-test.sh'); [ $? -gt 1 ] && broken "folder path in a binary file"
[ -n "$hits" ] && { echo "BLOCKED, folder path of a computer in:"; echo "$hits"; bad=1; }
rule "password in a file" '(storePassword|keyPassword|client_secret)["'"'"' ]*[=:] *["'"'"'][^"'"'"'$]{4,}'
files=$(git ls-files -- '*.keystore' '*.jks' '*.p12' '*.pem' 'secrets/*' '*local.properties')
[ -n "$files" ] && { echo "BLOCKED, these files must stay on the computer:"; echo "$files"; bad=1; }
if [ -f secrets/private-terms.txt ]; then
  terms="$(git rev-parse --git-dir)/private-terms.tmp"
  tr -d '\r' < secrets/private-terms.txt | grep -v '^$' > "$terms"
  hits=$(git grep --cached -a -l -i -F -f "$terms" -- .); [ $? -gt 1 ] && broken "private words"
  rm -f "$terms"
  [ -n "$hits" ] && { echo "BLOCKED, a word from secrets/private-terms.txt:"; echo "$hits"; bad=1; }
fi
[ $bad = 0 ] && echo "Secret scan: nothing private found."
exit $bad
