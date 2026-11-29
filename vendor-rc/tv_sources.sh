#!/system/bin/sh
# [2026-11-28] Input-switch helper for the "TV Sources" app (com.local.tvsources).
# The firmware has no TIF inputs, so a normal app cannot switch HDMI/AV/TV.
# The vendor TV-API does it on its own key codes (hotkey.xml <SourceKeyScope>),
# but apps may not inject keys. This helper listens on 127.0.0.1:47011 ONLY
# (not reachable from the LAN), reads one word, and presses the matching
# vendor key. Anything not in the list below is ignored.
# Revert: delete this file and /system/etc/init/tv_sources.rc, reboot.

if [ "$1" = "--handle" ]; then
  read -r cmd
  cmd=$(echo "$cmd" | tr -dc 'a-z0-9')
  case "$cmd" in
    hdmi1) k=KEYCODE_TV_INPUT_HDMI1 ;;
    hdmi2) k=KEYCODE_TV_INPUT_HDMI2 ;;
    hdmi3) k=KEYCODE_TV_INPUT_HDMI3 ;;
    av)    k=KEYCODE_TV_INPUT_AV1 ;;
    atv)   k=KEYCODE_TV_INPUT_ATV ;;
    dtv)   k=KEYCODE_TV_INPUT_DVBT ;;
    ping)  echo ok; exit 0 ;;
    *)     echo bad; exit 0 ;;
  esac
  input keyevent "$k" && echo ok
  log -t TvSources "switched: $cmd"
  exit 0
fi

while :; do
  nc -L -s 127.0.0.1 -p 47011 /system/bin/sh /system/bin/tv_sources.sh --handle
  log -t TvSources "listener exited, restarting in 2 s"
  sleep 2
done
