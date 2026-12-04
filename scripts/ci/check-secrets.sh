#!/usr/bin/env bash
# CI check 6 (secrets): secrets leak scan over the WHOLE history, not just the current tree:
# a secret deleted in a later commit is still published by every clone.
# Scans every line ever added, on every branch, for credential shapes, and refuses
# any commit that ever tracked a .env file. Prints file and commit, never the value.
# Usage: scripts/ci/check-secrets.sh            (needs full history: fetch-depth 0)
set -uo pipefail
ROOT=$(cd "$(dirname "$0")/../.." && pwd)
cd "$ROOT"
fail=0

# A shallow checkout silently scans only the fetched commits, so the scan would
# pass without ever looking at the history it exists to protect.
if [ "$(git rev-parse --is-shallow-repository 2>/dev/null)" = "true" ]; then
  echo "FAIL shallow clone: the history scan needs full history (actions/checkout fetch-depth: 0)"
  exit 1
fi

# name|regex  (POSIX ERE). Google API keys (AIza...) are not listed: YouTube ships its public
# web keys inside its own JavaScript, which the traffic dumps contain by design.
RULES='private key|-----BEGIN (RSA |EC |DSA |OPENSSH |ENCRYPTED |PGP )?PRIVATE KEY( BLOCK)?-----
Google OAuth refresh token|1//0[0-9A-Za-z_-]{30,}
Google OAuth access token|ya29\.[0-9A-Za-z_-]{30,}
Google session cookie|(^|[ ;"])(SAPISID|__Secure-[13]PSID|__Secure-[13]PAPISID|LOGIN_INFO|HSID|SSID)=[A-Za-z0-9_/-]{16,}
GitHub token|gh[pousr]_[A-Za-z0-9]{36,}
GitHub fine-grained token|github_pat_[A-Za-z0-9_]{60,}
AWS access key|(^|[^A-Za-z0-9+/])AKIA[0-9A-Z]{16}([^A-Za-z0-9+/=]|$)
Slack token|xox[baprs]-[0-9A-Za-z-]{10,}
Stripe live key|sk_live_[0-9A-Za-z]{20,}
OpenAI/Anthropic key|sk-(ant-|proj-)?[A-Za-z0-9_-]{32,}
Wi-Fi key|(psk|PreSharedKey|wpa_passphrase)[" ]*[=:>][" ]*"?[^"<*$ ]{8,}'

echo "== .env files in history"
# -m: a .env first seen while resolving a conflict is added by the merge commit.
# --no-renames: a file renamed to .env is an add, not an invisible R entry.
if git log --all -m --no-renames --format='%h' --name-only --diff-filter=A | grep -E '(^|/)\.env(\..+)?$' | grep -vE '\.example$' >/tmp/env.txt; then
  while read -r f; do echo "FAIL a commit added $f (secrets belong in an untracked .env)"; done </tmp/env.txt
  fail=1
fi

echo "== credential shapes in every added line of every commit"
commits=$(git rev-list --all | wc -l)
[ "$commits" -gt 0 ] || { echo "FAIL no commits found to scan (shallow clone? the checkout needs fetch-depth 0)"; exit 1; }
alt=$(printf '%s\n' "$RULES" | cut -d'|' -f2- | paste -sd'|' -)
# -U0: only the changed lines; binary files (APKs, images, dex) are skipped by git as "Binary files differ"
# -m: without it `git log -p` prints no diff at all for a merge commit, so a secret
#     typed into a conflict resolution would never be scanned.
git log --all -m -p -U0 --no-color --format='@@COMMIT %h' >/tmp/hist.txt 2>/dev/null
awk '/^@@COMMIT /{c=$2; next} /^\+\+\+ b\//{f=substr($0,7); next} /^\+/{print c "\t" f "\t" substr($0,2)}' /tmp/hist.txt \
  | grep -aE -- "$alt" >/tmp/hits.txt || true
if [ -s /tmp/hits.txt ]; then
  while IFS=$'\t' read -r c f line; do
    while IFS='|' read -r name rx; do
      if printf "%s" "$line" | grep -aqE -- "$rx"; then echo "FAIL $name in $f (commit $c)"; fi
    done <<<"$RULES"
  done </tmp/hits.txt | sort -u | head -50
  fail=1
fi
echo "scanned $commits commits"
rm -f /tmp/hist.txt

[ "$fail" = 0 ] && echo "no secrets found in history"
exit "$fail"
