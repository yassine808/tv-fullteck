#!/system/bin/sh
echo "=== udp sockets with remote port 443 (01BB):"
cat /proc/net/udp /proc/net/udp6 2>/dev/null | awk 'NR==1 || $3 ~ /:01BB$/ {print}'
echo "=== count:"
cat /proc/net/udp /proc/net/udp6 2>/dev/null | awk '$3 ~ /:01BB$/' | wc -l
echo "=== iptables nat OUTPUT:"
iptables -t nat -L OUTPUT -n -v 2>/dev/null
echo "=== iptables filter OUTPUT udp:"
iptables -L OUTPUT -n -v 2>/dev/null | head -12
