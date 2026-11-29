#!/system/bin/sh
echo "=== iptables sanity:"
iptables -L OUTPUT -n -v 2>&1 | head -5

# counters instead of LOG
iptables -I OUTPUT 1 -p tcp --dport 8888 -j ACCEPT 2>&1
iptables -I OUTPUT 1 -p tcp --dport 443 -j ACCEPT 2>&1

echo "=== rules installed:"
iptables -L OUTPUT -n -v 2>&1 | head -5

settings put global http_proxy 192.168.1.45:8888
echo "proxy: $(settings get http_proxy)"

am force-stop com.google.android.youtube.tv
sleep 1
am start -a android.intent.action.VIEW \
  -d 'https://www.youtube.com/watch?v=dQw4w9WgXcQ' \
  -n com.google.android.youtube.tv/com.google.android.apps.youtube.tv.activity.ShellActivity >/dev/null 2>&1
sleep 28

echo "=== counters after playback:"
iptables -L OUTPUT -n -v 2>&1 | grep -E 'dpt:(8888|443)'

settings put global http_proxy :0
settings delete global http_proxy >/dev/null 2>&1
iptables -D OUTPUT -p tcp --dport 8888 -j ACCEPT 2>/dev/null
iptables -D OUTPUT -p tcp --dport 443 -j ACCEPT 2>/dev/null
echo "proxy restored: $(settings get http_proxy)"
