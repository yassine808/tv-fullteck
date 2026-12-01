#!/system/bin/sh
# [2026-12-01] Root helper for the console home (com.tvhome.modern).
#
# 1. The remote's power button, as Reglages > Alimentation says:
#      power_short  one press   0 standby (default)   1 power off
#      power_long   long press  0 power off (default) 1 power menu   2 nothing
#    Android's PhoneWindowManager does standby on a press and power-off on a long press by itself
#    (instantly); it cannot power off on a short press. Only while power_short=1 does this service
#    take the button over: power_button_short_press=0, power_button_long_press=0|1, and it watches
#    KEY_POWER with getevent. The press that wakes the TV (mLastWakeTime < 2.5 s) is ignored.
#    Otherwise both settings follow the choice and the stock handling stays.
# 2. Requests from the app, one line in /data/data/com.tvhome.modern/files/power_req, polled every s:
#      sleep | off | reboot          standby, shutdown, restart
#      mode <w> <h> <hz>             cmd display set-user-preferred-display-mode (Reglages > Affichage)
#      stop <package>                am force-stop (music app left when another app opens)
#      install                       pm install -r files/update.apk (automatic updates)
# 3. Pref uhd=1: vendor.display-size / sys.display-size = 3840x2160, so players offer 4K video on
#    this 4K panel although the interface is drawn at 1080p. Applied at start and on change.
# It touches files/power_alive every 2 s so the app knows it runs.
#
# Control: power_key.sh status
# Revert:  delete this file and /system/etc/init/power_key.rc, then
#          settings delete global power_button_short_press; settings delete global power_button_long_press
#          setprop vendor.display-size ""; setprop sys.display-size ""
APP=com.tvhome.modern
PREFS=/data/data/$APP/shared_prefs/settings.xml
FILES=/data/data/$APP/files
REQ=$FILES/power_req
TAG=PowerKey

say() { log -t $TAG "$*"; }

pref() {
  v=$(grep -o "name=\"$1\" value=\"[0-9]*\"" "$PREFS" 2>/dev/null | tail -1 | grep -o '[0-9]*"$' | tr -d '"')
  case "$v" in ''|*[!0-9]*) echo "$2" ;; *) echo "$v" ;; esac
}

now_ms() { awk '{printf "%d", $1*1000}' /proc/uptime; }

# 1 when this service handles the button itself (one press = power off)
handling() {
  [ -f "$PREFS" ] || { echo 0; return; }
  [ "$(pref power_short 0)" = 1 ] && echo 1 || echo 0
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
  h=$(handling); l=$(pref power_long 0); u=$(pref uhd 1)
  key="$h/$l/$u"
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
  if [ "$u" = 1 ]; then size=3840x2160; else size=; fi
  [ "$(getprop vendor.display-size)" = "$size" ] || setprop vendor.display-size "$size"
  [ "$(getprop sys.display-size)" = "$size" ] || setprop sys.display-size "$size"
  say "policy handled=$h long=$l uhd=$u"
}

act() {
  say "request: $*"
  case "$1" in
    sleep)  input keyevent KEYCODE_SLEEP ;;
    off)    svc power shutdown ;;
    reboot) svc power reboot ;;
    mode)
      case "$2$3$4" in *[!0-9]*|'') say "bad mode"; return ;; esac
      cmd display set-user-preferred-display-mode "$2" "$3" "$4" ;;
    stop)
      case "$2" in *[!a-zA-Z0-9._]*|'') say "bad package"; return ;; esac
      [ "$2" = $APP ] && return
      am force-stop "$2" ;;
    install)
      f=$FILES/update.apk
      [ -f "$f" ] || { say "no update.apk"; return; }
      cp "$f" /data/local/tmp/tvhome-update.apk && chmod 644 /data/local/tmp/tvhome-update.apk
      say "install: $(pm install -r /data/local/tmp/tvhome-update.apk 2>&1 | tail -1)"
      rm -f /data/local/tmp/tvhome-update.apk "$f"
      am start -n $APP/.HomeActivity >/dev/null 2>&1 ;;
  esac
}

restore() {
  settings delete global power_button_short_press >/dev/null 2>&1
  settings delete global power_button_long_press >/dev/null 2>&1
}

if [ "$1" = status ]; then
  echo "power_short  : $(pref power_short 0)  (0 standby, 1 off)"
  echo "power_long   : $(pref power_long 0)  (0 off, 1 menu, 2 nothing)"
  echo "uhd          : $(pref uhd 1)  display-size=$(getprop vendor.display-size)"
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
      m=$(head -1 "$REQ" 2>/dev/null); rm -f "$REQ"
      set -- $m
      act "$@"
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
      [ "$(handling)" = 1 ] || continue
      w=$(dumpsys power | grep -m1 -oE 'mWakefulness=[A-Za-z]+')
      ago=$(dumpsys power | grep -m1 -oE 'mLastWakeTime=[0-9]+ \([0-9]+ ms ago' | grep -oE '\([0-9]+' | tr -d '(')
      [ "$w" = mWakefulness=Awake ] || skip=1
      [ -n "$ago" ] && [ "$ago" -lt 2500 ] && skip=1
      ;;
    UP)
      [ "$down" = 0 ] && continue
      dt=$(( $(now_ms) - down )); down=0
      [ "$(handling)" = 1 ] || continue
      say "KEY_POWER ${dt}ms skip=$skip"
      [ "$skip" = 1 ] && continue
      if [ "$dt" -ge 900 ]; then
        [ "$(pref power_long 0)" = 0 ] && act off   # 1: Android shows its menu; 2: nothing
      else
        act off
      fi
      ;;
  esac
done

kill $POLLER 2>/dev/null
restore
say "getevent ended, stock power button restored"
