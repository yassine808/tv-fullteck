#!/system/bin/sh
am force-stop com.google.android.youtube.tv
sleep 1
am start -a android.intent.action.VIEW \
  -d 'https://www.youtube.com/watch?v=1La4QzGeaaQ' \
  -n com.google.android.youtube.tv/com.google.android.apps.youtube.tv.activity.ShellActivity >/dev/null 2>&1
sleep 6
screencap -p /data/local/tmp/ad_t6.png
echo "t6 captured"
sleep 5
screencap -p /data/local/tmp/ad_t11.png
echo "t11 captured"
ls -l /data/local/tmp/ad_t6.png /data/local/tmp/ad_t11.png
