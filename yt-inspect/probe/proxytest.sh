#!/system/bin/sh
# Does the YouTube TV app honour Android's global HTTP proxy?
# Point it at a dead local port and log any connection attempt in the kernel.
iptables -I OUTPUT 1 -p tcp --dport 8888 -j LOG --log-prefix "PROXYTEST: " 2>/dev/null
dmesg -c >/dev/null 2>&1

settings put global http_proxy 127.0.0.1:8888
echo "proxy now: $(settings get global http_proxy)"

am force-stop com.google.android.youtube.tv
sleep 1
am start -a android.intent.action.VIEW \
  -d 'https://www.youtube.com/watch?v=dQw4w9WgXcQ' \
  -n com.google.android.youtube.tv/com.google.android.apps.youtube.tv.activity.ShellActivity >/dev/null 2>&1
sleep 25

echo "=== kernel hits on :8888:"
dmesg | grep PROXYTEST | head -20
echo "=== hit count: $(dmesg | grep -c PROXYTEST)"

# restore
settings put global http_proxy :0
settings delete global http_proxy >/dev/null 2>&1
iptables -D OUTPUT -p tcp --dport 8888 -j LOG 2>/dev/null
echo "proxy restored: $(settings get global http_proxy)"
