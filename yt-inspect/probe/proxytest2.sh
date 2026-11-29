#!/system/bin/sh
# Control: prove iptables LOG + dmesg capture works, using port 443.
dmesg -c >/dev/null 2>&1
iptables -I OUTPUT 1 -p tcp --dport 443 -m limit --limit 30/minute -j LOG --log-prefix "CTRL443: " 2>/dev/null

# Test: global proxy pointed at the TV's own LAN IP, nothing listening there.
# (Not loopback, because Chromium bypasses proxies for 127.0.0.1.)
iptables -I OUTPUT 1 -p tcp --dport 8888 -j LOG --log-prefix "PROXYTEST: " 2>/dev/null

settings put global http_proxy 192.168.1.45:8888
echo "proxy: $(settings get global http_proxy)"

am force-stop com.google.android.youtube.tv
sleep 1
am start -a android.intent.action.VIEW \
  -d 'https://www.youtube.com/watch?v=dQw4w9WgXcQ' \
  -n com.google.android.youtube.tv/com.google.android.apps.youtube.tv.activity.ShellActivity >/dev/null 2>&1
sleep 28

D=$(dmesg)
echo "=== control 443 hits: $(echo "$D" | grep -c CTRL443)"
echo "=== proxy 8888 hits: $(echo "$D" | grep -c PROXYTEST)"
echo "$D" | grep PROXYTEST | head -5

settings put global http_proxy :0
settings delete global http_proxy >/dev/null 2>&1
iptables -D OUTPUT -p tcp --dport 443 -m limit --limit 30/minute -j LOG 2>/dev/null
iptables -D OUTPUT -p tcp --dport 8888 -j LOG 2>/dev/null
echo "proxy restored: $(settings get global http_proxy)"
