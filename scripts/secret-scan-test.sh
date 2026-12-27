#!/bin/bash
# Plants made-up secrets in an empty repository and checks that the scanner blocks every one of them.
scan="$(cd "$(dirname "$0")" && pwd)/secret-scan.sh"; dir=$(mktemp -d); trap 'rm -rf "$dir"' EXIT
cd "$dir" && git init -q . && mkdir -p secrets scripts && echo "Zyxwv Private" > secrets/private-terms.txt && echo secrets/ > .gitignore
g=0a1b2c3d; failed=0
try() { # expected, name, content
  printf '%s\n' "$3" > "$2"; git add -f "$2"; out=$(bash "$scan" 2>&1); code=$?; git rm -q --cached "$2"; rm -f "$2"
  [ "$code" = "$1" ] || { echo "WRONG for $2 ($3): exit $code"; echo "$out"; failed=1; }
}
try 0 fine.txt "ordinary text, me@example.com, 11111111-2222-3333-4444-555555555555"
try 1 id.kt "val id = \"$g-1a2b-3c4d-5e6f-0123456789ab\""
try 1 mail.md "write to somebody@gm""ail.com"
try 1 path.md "C:\\Us""ers\\Someperson\\notes"
try 1 data.db "$(printf 'SQLite\001\002place\\us''ers\\someperson\\appdata\\local\\temp')"
try 1 key.txt "-----BEGIN RSA PRIV""ATE KEY-----"
try 1 token.txt "ghp_$(printf 'a%.0s' {1..36})"
try 1 word.md "by zyxwv private"
try 1 my.jks "x"
[ $failed = 0 ] && echo "Secret scanner test: passed."; exit $failed
