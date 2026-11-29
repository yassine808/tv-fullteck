#!/system/bin/sh
LOG=/data/local/tmp/yt-open2.log
rm -f $LOG

# ensure CA present in both stores, both hash names
mount -o remount,rw / 2>/dev/null
mount -o remount,rw /apex/com.android.conscrypt 2>/dev/null
for d in /system/etc/security/cacerts /apex/com.android.conscrypt/cacerts; do
  cp /data/local/tmp/ca3.pem $d/084b60e2.0 2>/dev/null
  cp /data/local/tmp/ca3.pem $d/ea752baa.0 2>/dev/null
  chown root:root $d/084b60e2.0 $d/ea752baa.0 2>/dev/null
  chmod 644 $d/084b60e2.0 $d/ea752baa.0 2>/dev/null
  chcon u:object_r:system_file:s0 $d/084b60e2.0 $d/ea752baa.0 2>/dev/null
done
echo "installed: sys=$(ls /system/etc/security/cacerts | wc -l) apex=$(ls /apex/com.android.conscrypt/cacerts | wc -l)"

iptables -t nat -F OUTPUT 2>/dev/null
iptables -t nat -A OUTPUT -p tcp --dport 443 -j REDIRECT --to-ports 8080
settings put global http_proxy 127.0.0.1:8080

am force-stop com.google.android.youtube.tv
sleep 2
am start -n com.google.android.youtube.tv/com.google.android.apps.youtube.tv.activity.ShellActivity >/dev/null 2>&1

pid=""
i=0
while [ $i -lt 100 ]; do
  pid=$(pidof com.google.android.youtube.tv 2>/dev/null)
  if [ -n "$pid" ]; then break; fi
  sleep 0.05
  i=$((i+1))
done
echo "pid=$pid"

strace -f -e trace=%file,network -tt -p $pid -o $LOG 2>/dev/null &
spid=$!
sleep 22
kill $spid 2>/dev/null
sleep 1

echo "=== lines: $(wc -l < $LOG 2>/dev/null)"
echo "=== our CA hash lookups (084b60e2 / ea752baa):"
grep -E '084b60e2|ea752baa' $LOG | head -20
echo "=== count of any cacerts opens:"
grep -c 'cacerts' $LOG
echo "=== distinct cacerts files touched:"
grep -oE '/[a-z/]*cacerts/[0-9a-f]+\.0' $LOG | sort -u | head -30
