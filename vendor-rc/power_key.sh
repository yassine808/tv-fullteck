#!/system/bin/sh
# [2026-12-01] The remote's power button, as Reglages > Alimentation says.
#
#   power_short  one press   0 standby (default)   1 power off
#   power_long   long press  0 power off (default) 1 power menu   2 nothing
#   power_anim   1 (default) the goodbye animation (com.tvhome.modern/.ByeActivity) plays first
#
# Android's PhoneWindowManager does standby on a short press and power-off on a long press by
# itself. It cannot shut down on a short press, and it cannot play anything first, so while
# either is wanted this service takes the button over: it sets the global settings
# power_button_short_press=0 (nothing) and power_button_long_press=0 or 1, watches KEY_POWER with
# getevent, and starts the animation, which asks for the action back through
# /data/data/com.tvhome.modern/files/power_req. Otherwise it leaves the stock behaviour alone
# (both settings deleted, or long press set to the chosen value).
# The press that wakes the TV from standby is ignored (mLastWakeTime < 2.5 s ago).
#
# Also carries out power_req written by Reglages (standby now, restart, power off) and touches
# files/power_alive every 2 s so the app knows the service runs.
#
# Control: power_key.sh status
# Revert:  delete this file and /system/etc/init/power_key.rc, then
#          settings delete global power_button_short_press; settings delete global power_button_long_press
APP=com.tvhome.modern
PREFS=/data/data/$APP/shared_prefs/settings.xml
FILES=/data/data/$APP/files
REQ=$FILES/power_req
TAG=PowerKey

say() { log -t $TAG "$*"; }

pref() {
  v=$(grep -o "name=\"$1\" value=\"[0-9]*\"" "$PREFS" 2>/dev/null | grep -o '[0-9]*"$' | tr -d '"')
  case "$v" in ''|*[!0-9]*) echo "$2" ;; *) echo "$v" ;; esac
}

now_ms() { awk '{printf "%d", $1*1000}' /proc/uptime; }

# 1 when this service handles the button itself
handling() {
  [ -f "$PREFS" ] || { echo 0; return; }
  if [ "$(pref power_short 0)" = 1 ] || [ "$(pref power_anim 1)" = 1 ]; then echo 1; else echo 0; fi
}

put() {   # put <setting> <value|delete>
  cur=$(settings get global "$1" 2>/dev/null)
  if [ "$2" = delete ]; then
    [ "$cur" = null ] || settings delete global "$1" >/dev/null 2>&1
  else
    [ "$cur" = "$2" ] || settings put global "$1" "$2"
  fi
}

LAST_POLICY=
apply_policy() {
  h=$(handling); l=$(pref power_long 0)
  key="$h/$l"
  [ "$key" = "$LAST_POLICY" ] && return
  LAST_POLICY=$key
  if [ "$h" = 1 ]; then
    put power_button_short_press 0
    if [ "$l" = 1 ]; then put power_button_long_press 1; else put power_button_long_press 0; fi
  else
    put power_button_short_press delete
    case "$l" in
      1) put power_button_long_press 1 ;;
      2) put power_button_long_press 0 ;;
      *) put power_button_long_press delete ;;
    esac
  fi
  say "policy handled=$h long=$l"
}

act() {
  say "action $1"
  case "$1" in
    sleep)  input keyevent KEYCODE_SLEEP ;;
    off)    svc power shutdown ;;
    reboot) svc power reboot ;;
  esac
}

# the animation asks for the action itself; without it (app missing) act after 3 s anyway
bye() {
  rm -f "$REQ"
  if [ "$(pref power_anim 1)" = 1 ] && am start -n $APP/.ByeActivity --es mode "$1" >/dev/null 2>&1; then
    i=0
    while [ $i -lt 30 ]; do
      [ -f "$REQ" ] && return 0   # the poller picks it up
      sleep 0.1; i=$((i + 1))
    done
  fi
  act "$1"
}

restore() {
  settings delete global power_button_short_press >/dev/null 2>&1
  settings delete global power_button_long_press >/dev/null 2>&1
}

if [ "$1" = status ]; then
  echo "power_short  : $(pref power_short 0)  (0 standby, 1 off)"
  echo "power_long   : $(pref power_long 0)  (0 off, 1 menu, 2 nothing)"
  echo "power_anim   : $(pref power_anim 1)"
  echo "handling     : $(handling)"
  echo "short_press  : $(settings get global power_button_short_press)"
  echo "long_press   : $(settings get global power_button_long_press)"
  echo "policy       : $(dumpsys window policy | grep -E 'mShortPressOnPowerBehavior|mLongPressOnPowerBehavior' | tr -s ' ' | tr '\n' ' ')"
  for p in $(pidof sh 2>/dev/null); do
    tr '\0' ' ' < /proc/$p/cmdline 2>/dev/null | grep -q '/power_key\.sh $' && echo "service pid  : $p"
  done
  exit 0
fi

# one instance only
for p in $(pidof sh 2>/dev/null); do
  [ "$p" = "$$" ] && continue
  tr '\0' ' ' < /proc/$p/cmdline 2>/dev/null | grep -q '/power_key\.sh $' && { say "already running (pid $p)"; exit 0; }
done

say "service start"
trap 'restore; exit 0' TERM INT HUP
apply_policy

# requests, heartbeat and policy, every second
(
  n=0
  while :; do
    if [ -f "$REQ" ]; then
      m=$(cat "$REQ" 2>/dev/null); rm -f "$REQ"
      case "$m" in sleep|off|reboot) act "$m" ;; esac
    fi
    n=$((n + 1))
    if [ $((n % 2)) = 0 ] && [ -d "$FILES" ]; then
      touch "$FILES/power_alive" 2>/dev/null
    fi
    [ $((n % 3)) = 0 ] && apply_policy
    sleep 1
  done
) &
POLLER=$!

down=0
skip=0
getevent -l 2>/dev/null | while read -r dev type code val; do
  [ "$code" = KEY_POWER ] || continue
  case "$val" in
    DOWN)
      down=$(now_ms); skip=0
      w=$(dumpsys power | grep -m1 -oE 'mWakefulness=[A-Za-z]+')
      ago=$(dumpsys power | grep -m1 -oE 'mLastWakeTime=[0-9]+ \([0-9]+ ms ago' | grep -oE '\([0-9]+' | tr -d '(')
      [ "$w" = mWakefulness=Awake ] || skip=1
      [ -n "$ago" ] && [ "$ago" -lt 2500 ] && skip=1
      ;;
    UP)
      [ "$down" = 0 ] && continue
      dt=$(( $(now_ms) - down )); down=0
      say "KEY_POWER ${dt}ms skip=$skip"
      [ "$skip" = 1 ] && { say "press ignored (it woke the TV)"; continue; }
      [ "$(handling)" = 1 ] || continue
      if [ "$dt" -ge 900 ]; then
        case "$(pref power_long 0)" in
          0) say "long press ${dt}ms: power off"; bye off ;;
          *) ;;   # 1: Android shows its power menu; 2: nothing
        esac
      else
        if [ "$(pref power_short 0)" = 1 ]; then
          say "press ${dt}ms: power off"; bye off
        else
          say "press ${dt}ms: standby"; bye sleep
        fi
      fi
      ;;
  esac
done

# getevent ended (should not happen): give the button back to Android
kill $POLLER 2>/dev/null
restore
say "getevent ended, stock power button restored"
