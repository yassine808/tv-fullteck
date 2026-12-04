#!/system/bin/sh
# [2026-11-29] YouTube TV ad blocker, running entirely on the TV (no PC needed).
#
#   proxy   : Mitm (yt-inspect/proxy/src/Mitm.java, dexed) under app_process,
#             listening on 127.0.0.1:8080, files in /data/local/yt-adblock.
#   trust   : Cobalt only trusts roots inside its own base.apk, so a CA-patched
#             copy (base-labca.apk) is bind-mounted over the installed one.
#   scope   : ONLY the YouTube TV uid is redirected. The kernel has no xt_owner,
#             so uid policy routing (ip rule uidrange -> table 777) tags its
#             packets with route realm 7, and nat/filter match on that realm.
#             Every other app's traffic is never touched.
#   safety  : fail-open. The redirect exists only while the proxy answers AND
#             the patched apk is mounted. Otherwise the rules are removed and
#             YouTube simply runs stock (with ads) instead of losing network.
#
# Control:  touch /data/local/yt-adblock/disabled   -> blocker off (stock YouTube)
#           rm    /data/local/yt-adblock/disabled   -> blocker on again (within 5 s)
#           yt_adblock.sh off                       -> same as touch, and clean up now
#           yt_adblock.sh status
# Revert:   delete this file and /system/etc/init/yt_adblock.rc, reboot.

D=/data/local/yt-adblock
PKG=com.google.android.youtube.tv
PORT=8080
TABLE=777
REALM=7
PREF=9000
STOCK_SIZE=8262729          # base.apk of YouTube TV 5.30.340 as installed
PATCHED=$D/base-labca.apk
PATCHED_SIZE=$(stat -c %s "$PATCHED" 2>/dev/null)
LOG=$D/proxy.log
TAG=YtAdblock

say() { log -t $TAG "$*"; }

yt_uid() { stat -c %u /data/data/$PKG 2>/dev/null; }

base_apk() { pm path $PKG 2>/dev/null | grep '/base.apk$' | head -1 | cut -d: -f2; }

proxy_pid() {
  for p in $(pidof app_process app_process32 2>/dev/null); do
    grep -q 'Mitm' /proc/$p/cmdline 2>/dev/null && { echo $p; return; }
  done
}

proxy_up() { nc -z -w 2 127.0.0.1 $PORT >/dev/null 2>&1; }

start_proxy() {
  cd $D || return
  CLASSPATH=$D/mitm.dex app_process \
    -Ddump=$D/dump -Dnodump=true -Drewrite=true -Dinterceptall=true \
    -Dmediaump=true -Dumpfilter=true -Dumpmedia=dropstream \
    / Mitm $PORT $D/certs >>$LOG 2>&1 &
  say "proxy started (pid $!)"
}

stop_proxy() {
  p=$(proxy_pid); [ -n "$p" ] && kill $p && say "proxy stopped"
}

RULES=0
SIG=""

rules_off() {
  while iptables -t nat -D OUTPUT -m realm --realm $REALM -p tcp --dport 443 -j REDIRECT --to-ports $PORT 2>/dev/null; do :; done
  while iptables -D OUTPUT -m realm --realm $REALM -p udp --dport 443 -j REJECT 2>/dev/null; do :; done
  while ip rule del pref $PREF 2>/dev/null; do :; done
  ip route flush table $TABLE 2>/dev/null
  [ $RULES = 1 ] && say "redirect OFF"
  RULES=0; SIG=""
}

# Mirror the current default network into table 777 with realm 7.
sync_table() {
  r=$(ip -4 route get 8.8.8.8 uid 99999 2>/dev/null | head -1)
  dev=$(echo "$r" | sed -n 's/.* dev \([^ ]*\).*/\1/p')
  gw=$(echo "$r"  | sed -n 's/.* via \([0-9.]*\).*/\1/p')
  [ -z "$dev" ] && return 1
  sig="$dev/$gw"
  [ "$sig" = "$SIG" ] && return 0
  ip route flush table $TABLE 2>/dev/null
  ip -4 route show table "$dev" 2>/dev/null | grep -v '^default' | while read -r net rest; do
    ip route replace $net dev "$dev" scope link table $TABLE realm $REALM 2>/dev/null
  done
  if [ -n "$gw" ]; then
    ip route replace default via "$gw" dev "$dev" table $TABLE realm $REALM || return 1
  else
    ip route replace default dev "$dev" table $TABLE realm $REALM || return 1
  fi
  SIG="$sig"
  say "routing table $TABLE -> $sig"
}

rules_on() {
  uid=$1
  sync_table || { rules_off; return; }
  ip rule show | grep -q "^$PREF:.*uidrange $uid-$uid" || {
    while ip rule del pref $PREF 2>/dev/null; do :; done
    ip rule add pref $PREF uidrange $uid-$uid lookup $TABLE
  }
  iptables -C OUTPUT -m realm --realm $REALM -p udp --dport 443 -j REJECT 2>/dev/null ||
    iptables -I OUTPUT -m realm --realm $REALM -p udp --dport 443 -j REJECT
  iptables -t nat -C OUTPUT -m realm --realm $REALM -p tcp --dport 443 -j REDIRECT --to-ports $PORT 2>/dev/null ||
    iptables -t nat -A OUTPUT -m realm --realm $REALM -p tcp --dport 443 -j REDIRECT --to-ports $PORT
  [ $RULES = 0 ] && say "redirect ON for uid $uid"
  RULES=1
}

BASE=""
# 0 = patched apk is live, 1 = not possible (unknown version / missing files)
apk_ready() {
  cur=$(base_apk)        # re-resolve every pass: an update/reinstall moves base.apk
  [ -n "$cur" ] && [ -f "$cur" ] || return 1
  BASE=$cur
  [ -z "$PATCHED_SIZE" ] && return 1
  sz=$(stat -c %s "$BASE" 2>/dev/null)
  [ "$sz" = "$PATCHED_SIZE" ] && return 0
  if [ "$sz" != "$STOCK_SIZE" ]; then
    [ "$WARNED" = "$sz" ] || say "base.apk is $sz bytes, not the known $STOCK_SIZE (YouTube updated?) - blocker idle"
    WARNED=$sz
    return 1
  fi
  chcon u:object_r:apk_data_file:s0 "$PATCHED" 2>/dev/null
  mount --bind "$PATCHED" "$BASE" || return 1
  say "patched base.apk mounted over $BASE"
  am force-stop $PKG   # a running instance still holds the stock certs
  return 0
}

apk_off() {
  [ -n "$BASE" ] || BASE=$(base_apk)
  [ -n "$BASE" ] && [ "${PATCHED_SIZE:-0}" -gt 0 ] && [ "$(stat -c %s "$BASE" 2>/dev/null)" = "$PATCHED_SIZE" ] && {
    am force-stop $PKG
    umount "$BASE" 2>/dev/null || umount -l "$BASE"
    [ "$(stat -c %s "$BASE" 2>/dev/null)" = "$PATCHED_SIZE" ] || say "patched base.apk unmounted"
  }
}

if [ "$1" = "status" ]; then
  echo "disabled flag : $([ -f $D/disabled ] && echo yes || echo no)"
  echo "proxy pid     : $(proxy_pid)"
  echo "proxy answers : $(proxy_up && echo yes || echo no)"
  b=$(base_apk); echo "base.apk      : $(stat -c %s "$b" 2>/dev/null) bytes (patched=$PATCHED_SIZE stock=$STOCK_SIZE)"
  echo "ip rule       : $(ip rule show | grep "^$PREF:")"
  echo "table $TABLE     : $(ip route show table $TABLE | tr '\n' ';')"
  echo "nat redirect  : $(iptables -t nat -S OUTPUT | grep -c "realm 0x0*$REALM")"
  echo "quic reject   : $(iptables -S OUTPUT | grep -c "realm 0x0*$REALM")"
  exit 0
fi

# off: remove everything without starting the supervisor. yt-adblock.ps1 stop
# uses it because the disabled flag is only read by a live supervisor. The flag
# is set here too: otherwise a running supervisor puts the redirect back in 5 s.
if [ "$1" = "off" ]; then
  : > $D/disabled
  rules_off; stop_proxy; apk_off; exit 0
fi
if [ -n "$1" ]; then
  echo "usage: $0 [status|off]" >&2
  exit 2
fi

# one supervisor only: a second one fights over the same rules and pidfile.
# A supervisor's cmdline ends at the script path; status/off carry an argument.
for p in $(pidof sh 2>/dev/null); do
  [ "$p" = "$$" ] && continue
  tr '\0' ' ' < /proc/$p/cmdline 2>/dev/null | grep -q 'yt_adblock\.sh $' && { say "already running (pid $p) - exit"; exit 0; }
done

# fail-open: init stop, a manual kill or a hangup must not leave YouTube
# redirected to a dead proxy. The duplicate exit above is deliberately before
# this trap: it must not tear down the rules of the supervisor that owns them.
cleanup() {
  rules_off
  stop_proxy
  apk_off
}
trap 'cleanup; exit 0' INT TERM HUP

say "service start"
echo $$ > $D/service.pid
rules_off
FAILS=0
N=0
while :; do
  if [ -f $D/disabled ]; then
    if [ $RULES = 1 ] || [ -n "$(proxy_pid)" ]; then
      rules_off; stop_proxy; apk_off
    fi
    sleep 5; continue
  fi

  [ -z "$(proxy_pid)" ] && { rules_off; start_proxy; sleep 3; }

  if proxy_up; then
    FAILS=0
    uid=$(yt_uid)
    if [ -n "$uid" ] && apk_ready; then rules_on $uid; else rules_off; fi
  else
    rules_off
    FAILS=$((FAILS + 1))
    if [ $FAILS -ge 3 ]; then
      say "proxy not answering, restarting"
      stop_proxy; FAILS=0
    fi
  fi

  # keep the log bounded (proxy writes with O_APPEND, so truncation is safe)
  N=$((N + 1))
  if [ $((N % 60)) = 0 ] && [ "$(stat -c %s $LOG 2>/dev/null || echo 0)" -gt 4000000 ]; then
    : > $LOG
  fi
  sleep 5
done
