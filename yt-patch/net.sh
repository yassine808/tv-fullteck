#!/system/bin/sh
echo "=== established tcp to port 80 (0050):"
cat /proc/net/tcp /proc/net/tcp6 2>/dev/null | awk '$3 ~ /:0050$/ || $3 ~ /:01BB$/ {print $2, $3, $4}'
echo "=== established tcp to 443 (should be loopback 8080):"
cat /proc/net/tcp /proc/net/tcp6 2>/dev/null | awk '$3 ~ /:01BB$/ {print $2, $3, $4}' | head
echo "=== all non-loopback established:"
cat /proc/net/tcp /proc/net/tcp6 2>/dev/null | awk '$4 == "01" {print $2, $3}' | grep -v '0100007F' | head -20
echo "=== uid 10056 tcp:"
cat /proc/net/tcp 2>/dev/null | awk 'NR>1 {print}' | head -0
echo "=== dns:"
getprop | grep -i dns
