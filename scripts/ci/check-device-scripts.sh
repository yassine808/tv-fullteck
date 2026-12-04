#!/usr/bin/env bash
# CI check 4 (device): the shell and init files pushed to the TV are safe to push.
#  - LF only: /system/bin/sh reads a CR as part of the command
#  - vendor-rc/*.sh start with #!/system/bin/sh and pass a POSIX syntax check (sh -n)
#  - every init service that runs /system/bin/<x>.sh has vendor-rc/<x>.sh in the repo
#  - shellcheck errors (not style) when shellcheck is installed
# Usage: scripts/ci/check-device-scripts.sh        (read-only)
set -uo pipefail
ROOT=$(cd "$(dirname "$0")/../.." && pwd)
cd "$ROOT"
fail=0
bad() { echo "FAIL $*"; fail=1; }

mapfile -t sh_files < <(git ls-files 'vendor-rc/*.sh' 'vendor-rc/*.sh.orig' 'yt-inspect/device/*.sh')
mapfile -t rc_files < <(git ls-files 'vendor-rc/*.rc' 'yt-inspect/device/*.rc')
if [ "${#sh_files[@]}" -eq 0 ] || [ "${#rc_files[@]}" -eq 0 ]; then
  bad "git ls-files found no device scripts (sparse checkout or wrong repo?)"
fi

for f in "${sh_files[@]}" "${rc_files[@]}"; do
  if grep -q $'\r' "$f"; then bad "$f: CRLF line endings (the TV's sh would break)"; fi
done

for f in "${sh_files[@]}"; do
  case "$f" in
    vendor-rc/*)
      head -1 "$f" | grep -q '^#!/system/bin/sh' || bad "$f: first line must be #!/system/bin/sh"
      ;;
  esac
  sh -n "$f" 2>/tmp/shn.txt || bad "$f: syntax: $(head -1 /tmp/shn.txt)"
done

if command -v shellcheck >/dev/null 2>&1; then
  for f in "${sh_files[@]}"; do
    case "$f" in *.orig) continue ;; esac
    shellcheck -s sh -S error "$f" >/tmp/sc.txt 2>&1 || bad "$f: shellcheck: $(grep -m1 -E 'SC[0-9]+' /tmp/sc.txt)"
  done
else
  echo "note: shellcheck not installed, skipped"
fi

for f in "${rc_files[@]}"; do
  while read -r script; do
    name=$(basename "$script")
    if ! git ls-files --error-unmatch "vendor-rc/$name" "yt-inspect/device/$name" >/dev/null 2>&1 \
       && [ ! -f "vendor-rc/$name" ] && [ ! -f "yt-inspect/device/$name" ]; then
      bad "$f: runs $script but no copy of $name is in the repo"
    fi
  done < <(grep -oE '/(system|data)/[^ ]+\.sh' "$f" | sort -u)
done

echo "checked ${#sh_files[@]} shell scripts, ${#rc_files[@]} init files"
[ "$fail" = 0 ] && echo "all device-script checks passed"
exit "$fail"
