#!/system/bin/sh
# Trace file syscalls of the YouTube app from launch, to find its trust store.
LOG=/data/local/tmp/yt-open.log
rm -f $LOG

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
echo "pid=$pid after $i tries"
if [ -z "$pid" ]; then echo "no pid"; exit 1; fi

strace -f -e trace=%file -tt -p $pid -o $LOG 2>/data/local/tmp/yt-strace.err &
spid=$!
sleep 20
kill $spid 2>/dev/null
sleep 1

echo "=== strace lines: $(wc -l < $LOG 2>/dev/null)"
echo "=== cert-related opens:"
grep -iE 'cert|\.pem|\.crt|\.p12|\.bks|keychain|trust' $LOG 2>/dev/null | head -40
echo "=== strace errors:"
head -5 /data/local/tmp/yt-strace.err 2>/dev/null
