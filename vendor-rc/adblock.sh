#!/system/bin/sh
# [2026-12-01] System-wide hosts ad blocker with a Settings toggle.
#
#   /system/etc/hosts.base     the stock hosts file, captured once by
#                              scripts/device/adblock.ps1 deploy
#   /system/etc/hosts.adblock  hosts.base + /data/local/adblock/hosts.blocklist
#
# This service bind-mounts hosts.adblock over /system/etc/hosts while the
# launcher pref adblock=1, and unmounts it when adblock=0. The stock file is
# never edited, so "off" and "revert" are a plain unmount.
#
# The toggle is Reglages > Confidentialite in com.tvhome.modern. The service
# reads shared_prefs/settings.xml every 2 s, the same way tv_idle.sh reads its
# timers. A missing pref means on.
#
# Control: adblock.sh status
# Revert:  delete this file, /system/etc/init/adblock.rc,
#          /system/etc/hosts.adblock and /system/etc/hosts.base, then reboot.
D=/data/local/adblock
PREFS=/data/data/com.tvhome.modern/shared_prefs/settings.xml
TARGET=/system/etc/hosts
BASE=/system/etc/hosts.base
ON=/system/etc/hosts.adblock
TAG=AdBlock

say() { log -t $TAG "$*"; }

pref() {
  v=$(grep -o 'name="adblock" value="[0-9]*"' "$PREFS" 2>/dev/null | grep -o '[0-9]*"$' | tr -d '"')
  case "$v" in ''|*[!0-9]*) echo 1 ;; *) echo "$v" ;; esac
}

is_mounted() {
  grep -q " $TARGET " /proc/mounts 2>/dev/null
}

apply() {
  want=$1
  if [ "$want" = 1 ]; then
    [ -f "$ON" ] || { say "missing $ON - stock hosts"; return 1; }
    is_mounted && return 0
    mount --bind "$ON" "$TARGET" || { say "bind failed"; return 1; }
    say "ON ($(grep -c '^127\.0\.0\.1 ' "$ON" 2>/dev/null) names)"
  else
    is_mounted || return 0
    umount "$TARGET" 2>/dev/null || umount -l "$TARGET" 2>/dev/null
    say "OFF (stock hosts)"
  fi
}

if [ "$1" = status ]; then
  echo "pref adblock : $(pref)"
  echo "hosts.adblock: $([ -f "$ON" ] && wc -l < "$ON" || echo missing) lines"
  echo "hosts.base   : $([ -f "$BASE" ] && wc -l < "$BASE" || echo missing) lines"
  echo "mounted      : $(is_mounted && echo yes || echo no)"
  echo "active names : $(grep -c '^127\.0\.0\.1 ' "$TARGET" 2>/dev/null)"
  p=$(cat $D/service.pid 2>/dev/null)
  echo "service pid  : ${p:-none}"
  exit 0
fi

# one supervisor only: a second one would fight over the same mount.
# Anchor on "/adblock.sh": a bare 'adblock\.sh $' also matches the YouTube
# supervisor /data/local/yt-adblock/yt_adblock.sh, which runs at every boot.
for p in $(pidof sh 2>/dev/null); do
  [ "$p" = "$$" ] && continue
  tr '\0' ' ' < /proc/$p/cmdline 2>/dev/null | grep -q '/adblock\.sh $' && { say "already running (pid $p)"; exit 0; }
done

mkdir -p $D
say "service start"
echo $$ > $D/service.pid
last=-1
n=0
while :; do
  p=$(pref)
  if [ "$p" != "$last" ]; then
    apply "$p"
    last=$p
  fi
  # re-apply if the mount disappeared (a remount, or a manual unmount)
  n=$((n + 1))
  if [ $((n % 30)) = 0 ] && [ "$p" = 1 ] && ! is_mounted; then
    apply 1
  fi
  sleep 2
done
