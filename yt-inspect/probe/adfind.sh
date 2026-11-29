#!/system/bin/sh
am force-stop com.google.android.youtube.tv
sleep 1
am start -a android.intent.action.VIEW \
  -d 'https://www.youtube.com/watch?v=dQw4w9WgXcQ' \
  -n com.google.android.youtube.tv/com.google.android.apps.youtube.tv.activity.ShellActivity >/dev/null 2>&1
prev="INIT"
i=0
while [ $i -lt 45 ]; do
  i=$((i+1))
  sleep 1
  D=$(dumpsys media_session 2>/dev/null)
  ST=$(echo "$D" | grep -m1 'state=PlaybackState' | grep -oE 'state=[A-Z]+\([0-9]\)')
  META=$(echo "$D" | grep -m1 'metadata: size=' | sed 's/^ *//')
  if [ "$META" != "$prev" ]; then
    echo "t=${i}s  CHANGE  $ST  $META"
    screencap -p /data/local/tmp/chg_$i.png
    prev="$META"
  fi
done
echo "=== captures:"
ls -l /data/local/tmp/chg_*.png 2>/dev/null
