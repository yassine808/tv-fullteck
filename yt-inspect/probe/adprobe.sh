#!/system/bin/sh
logcat -c
am force-stop com.google.android.youtube.tv
sleep 1
am start -a android.intent.action.VIEW \
  -d 'https://www.youtube.com/watch?v=1La4QzGeaaQ' \
  -n com.google.android.youtube.tv/com.google.android.apps.youtube.tv.activity.ShellActivity >/dev/null 2>&1
i=0
while [ $i -lt 14 ]; do
  i=$((i+1))
  sleep 1
  uiautomator dump /data/local/tmp/ui_$i.xml >/dev/null 2>&1
  SZ=$(wc -c < /data/local/tmp/ui_$i.xml 2>/dev/null)
  TXT=$(grep -o 'text="[^"]*"' /data/local/tmp/ui_$i.xml 2>/dev/null | grep -v 'text=""' | head -3 | tr '\n' ' ')
  DESC=$(grep -o 'content-desc="[^"]*"' /data/local/tmp/ui_$i.xml 2>/dev/null | grep -v 'content-desc=""' | head -3 | tr '\n' ' ')
  echo "t=${i}s size=$SZ txt=[$TXT] desc=[$DESC]"
done
logcat -d > /data/local/tmp/ad.log
echo "=== log size: $(wc -c < /data/local/tmp/ad.log)"
