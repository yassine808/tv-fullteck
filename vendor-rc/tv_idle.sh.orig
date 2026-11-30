#!/system/bin/sh
# [2026-11-28] Smart idle: screensaver after DREAM_MIN, standby after SLEEP_MIN
# without remote input -- but ONLY on the Android side (source "Media": home,
# apps) and only while nothing is playing. Live TV / HDMI windows do not keep
# the screen on, so Android's own timeout must stay "never"; on those sources
# the vendor's no_action_standby (4 h, with warning) remains the safety net.
# Revert: delete this file and /system/etc/init/tv_idle.rc, reboot.
DREAM_MIN=3
SLEEP_MIN=60

now_ms() { awk '{printf "%d", $1*1000}' /proc/uptime; }
last_busy=$(now_ms)
dreamed=0

busy() {
  # a window asked to keep the screen on (video players do)
  dumpsys window | grep -q "mHoldScreenWindow=Window" && return 0
  # a media session is playing (state 3 = PLAYING)
  dumpsys media_session | grep -qE "state=(3|PLAYING)" && return 0
  # an audio player is running (music, YouTube in background...)
  dumpsys audio | grep -q "state:started" && return 0
  return 1
}

dream_ready() {
  c=$(settings get secure screensaver_components)
  [ -n "$c" ] && [ "$c" != "null" ] || return 1
  pm path "${c%%/*}" >/dev/null 2>&1
}

while :; do
  sleep 30
  [ "$(dumpsys power | grep -m1 -oE "mWakefulness=[A-Za-z]+")" = "mWakefulness=Awake" ] || { dreamed=0; continue; }
  if [ "$(getprop sys.current.source.name)" != "Media" ]; then last_busy=$(now_ms); dreamed=0; continue; fi
  if busy; then last_busy=$(now_ms); dreamed=0; continue; fi

  ago=$(dumpsys power | grep -m1 -oE "lastUserActivityTime=[0-9]+ \([0-9]+ ms ago" | grep -oE "[0-9]+ ms" | grep -oE "[0-9]+")
  [ -n "$ago" ] || continue
  since_busy=$(( $(now_ms) - last_busy ))
  idle=$ago; [ "$since_busy" -lt "$idle" ] && idle=$since_busy
  [ "$ago" -lt 60000 ] && dreamed=0

  if [ "$idle" -ge $((SLEEP_MIN * 60000)) ]; then
    log -t TvIdle "idle ${idle}ms on Media, nothing playing: standby"
    input keyevent KEYCODE_SLEEP
    dreamed=0
    sleep 60
  elif [ "$idle" -ge $((DREAM_MIN * 60000)) ] && [ "$dreamed" = 0 ] && dream_ready; then
    log -t TvIdle "idle ${idle}ms on Media, nothing playing: screensaver"
    cmd dreams start-dreaming >/dev/null 2>&1
    dreamed=1
  fi
done
