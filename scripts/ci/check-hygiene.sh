#!/usr/bin/env bash
# CI check 4: repository hygiene (AGENTS.md sections 1 and 6).
#  - no tracked file near GitHub's 100 MB hard limit
#  - no private keys and none of the device credential dumps .gitignore holds back
#  - README.md is append-only: a push may add lines, never remove or rewrite them
#  - the tracked partition images still match their seals in meta/SHA256SUMS.txt
# Usage: BASE=<commit before the push> scripts/ci/check-hygiene.sh     (BASE defaults to HEAD~1)
set -uo pipefail
ROOT=$(cd "$(dirname "$0")/../.." && pwd)
cd "$ROOT"
fail=0
bad() { echo "FAIL $*"; fail=1; }

echo "== file sizes"
limit=$((95 * 1024 * 1024))
while IFS= read -r -d '' f; do
  [ -f "$f" ] || continue
  s=$(wc -c < "$f")
  [ "$s" -gt "$limit" ] && bad "$f is $((s / 1048576)) MB (GitHub rejects files over 100 MB)"
done < <(git ls-files -z)

echo "== secrets"
if git grep -I -l -E -e '-----BEGIN (RSA |EC |DSA |OPENSSH |ENCRYPTED )?PRIVATE KEY-----' -- . >/tmp/keys.txt; then
  while read -r f; do bad "$f contains a private key"; done </tmp/keys.txt
fi
for pat in 'meta/*WifiConfigStore*' 'meta/*bt_config*' 'meta/*accounts*' 'meta/*.db' '*.key' '*.srl'; do
  git ls-files -- "$pat" | while read -r f; do echo "FAIL $f matches a .gitignore secret rule but is tracked"; done
done | tee /tmp/sec.txt
[ -s /tmp/sec.txt ] && fail=1
if git grep -I -n -E '(psk|PreSharedKey)[" ]*[=:>][" ]*"?[^"<* ]{8,}' -- . ':!*.md' >/tmp/psk.txt; then
  while read -r l; do bad "possible Wi-Fi key: ${l:0:120}"; done </tmp/psk.txt
fi

# account credentials captured in traffic dumps: OAuth refresh/access tokens and Google session cookies
if git grep -I -l -E 'refresh_token["=: ]+[^"&, ]{20,}|ya29\.[A-Za-z0-9_-]{20,}|(SAPISID|__Secure-[13]PSID|LOGIN_INFO)=[^;" ]{20,}' -- . >/tmp/tok.txt; then
  bad "$(wc -l </tmp/tok.txt) tracked file(s) hold OAuth tokens or Google session cookies (first: $(head -1 /tmp/tok.txt)); revoke them and purge from history"
fi

echo "== README.md append-only"
base=${BASE:-}
if [ -z "$base" ] || [ "$base" = "0000000000000000000000000000000000000000" ]; then
  base=$(git rev-parse -q --verify HEAD~1 || true)
fi
if [ -n "$base" ] && git cat-file -e "$base" 2>/dev/null; then
  removed=$(git diff --unified=0 "$base" HEAD -- README.md | grep -E '^-[^-]|^-$' | grep -v '^---' || true)
  if [ -n "$removed" ]; then
    bad "README.md lost or changed lines since $base (it is an append-only log):"
    echo "$removed" | head -10
  fi
else
  echo "no base commit to compare, skipped"
fi

echo "== restore point seals"
n=0
while IFS= read -r f; do
  name=${f#images/}
  want=$(grep -E "  \*?${name//./\\.}\$" meta/SHA256SUMS.txt | head -1 | cut -d' ' -f1)
  if [ -z "$want" ]; then bad "$f has no entry in meta/SHA256SUMS.txt"; continue; fi
  got=$(sha256sum "$f" | cut -d' ' -f1)
  [ "$got" = "$want" ] || bad "$f does not match its seal (images/ must never change)"
  n=$((n + 1))
done < <(git ls-files 'images/*.img' 'images/*sectors*' 'images/*boot0*' 'images/*boot1*' | sort -u)
echo "verified $n images"

[ "$fail" = 0 ] && echo "all hygiene checks passed"
exit "$fail"
