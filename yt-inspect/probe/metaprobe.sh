#!/system/bin/sh
am force-stop com.google.android.youtube.tv
sleep 1
am start -a android.intent.action.VIEW \
  -d 'https://www.youtube.com/watch?v=1La4QzGeaaQ' \
  -n com.google.android.youtube.tv/com.google.android.apps.youtube.tv.activity.ShellActivity >/dev/null 2>&1
i=0
while [ $i -lt 16 ]; do
  i=$((i+1))
  sleep 1
  D=$(dumpsys media_session 2>/dev/null)
  ST=$(echo "$D" | grep -m1 'state=PlaybackState' | grep -oE 'state=[A-Z]+\([0-9]\)')
  META=$(echo "$D" | grep -m1 'metadata: size=' | sed 's/^ *//')
  echo "t=${i}s  $ST  $META"
done
