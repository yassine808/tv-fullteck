#!/system/bin/sh
am force-stop com.google.android.youtube.tv
sleep 1
am start -a android.intent.action.VIEW \
  -d 'https://www.youtube.com/watch?v=1La4QzGeaaQ' \
  -n com.google.android.youtube.tv/com.google.android.apps.youtube.tv.activity.ShellActivity >/dev/null 2>&1
for T in 20 35 50 65 80 95; do
  NOW=$(date +%s)
  # crude pacing: sleep until T seconds after start
  sleep 15
  screencap -p /data/local/tmp/sweep_$T.png
  echo "t=$T size=$(wc -c < /data/local/tmp/sweep_$T.png)"
done
