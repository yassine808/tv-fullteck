#!/system/bin/sh
# Poll playback position at 1 Hz across a video that is known to serve a mid-roll.
am force-stop com.google.android.youtube.tv
sleep 1
am start -a android.intent.action.VIEW \
  -d 'https://www.youtube.com/watch?v=1La4QzGeaaQ' \
  -n com.google.android.youtube.tv/com.google.android.apps.youtube.tv.activity.ShellActivity >/dev/null 2>&1

: > /data/local/tmp/pos.log
i=0
while [ $i -lt 160 ]; do
  i=$((i+1))
  L=$(dumpsys media_session 2>/dev/null | grep -m1 'state=PlaybackState')
  ST=$(echo "$L" | grep -oE 'state=[A-Z]+' | head -1)
  POS=$(echo "$L" | grep -oE 'position=[0-9]+' | head -1 | cut -d= -f2)
  META=$(dumpsys media_session 2>/dev/null | grep -m1 'metadata: size=' | sed 's/^ *//' | cut -c1-70)
  echo "$i|$ST|$POS|$META" >> /data/local/tmp/pos.log
  sleep 1
done
echo "done"
