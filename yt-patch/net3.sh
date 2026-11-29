#!/system/bin/sh
dec() {
  # $1 = hex ip:port in /proc format
  echo "$1"
}
echo "=== uid 10056 ALL tcp (local remote state):"
cat /proc/net/tcp /proc/net/tcp6 2>/dev/null | awk '$8 == 10056 {print "  "$2" -> "$3" st="$4}'
echo "=== uid 10056 ALL udp:"
cat /proc/net/udp /proc/net/udp6 2>/dev/null | awk '$8 == 10056 {print "  "$2" -> "$3" st="$4}'
echo "=== distinct remote ports for uid 10056 tcp:"
cat /proc/net/tcp /proc/net/tcp6 2>/dev/null | awk '$8 == 10056 {n=split($3,a,":"); print a[n]}' | sort | uniq -c
echo "=== app data dirs:"
ls -la /sdcard/Android/data/com.google.android.youtube.tv 2>/dev/null | head -5
du -sh /data/data/com.google.android.youtube.tv 2>/dev/null
