#!/system/bin/sh
echo "=== all conntrack: dport histogram for local src ==="
cat /proc/net/nf_conntrack 2>/dev/null | grep 'src=192.168.1.45 ' | sed 's/.*dport=\([0-9]*\).*/\1/' | sort -n | uniq -c | sort -rn | head -15
echo "=== udp/tcp entries (proto, dport, dst) ==="
cat /proc/net/nf_conntrack 2>/dev/null | grep 'src=192.168.1.45 ' | awk '{print $3, $4, $6, $7, $8}' | sort | uniq -c | sort -rn | head -25
echo "=== raw first 6 ==="
cat /proc/net/nf_conntrack 2>/dev/null | grep 'src=192.168.1.45 ' | head -6
echo "=== nat counters ==="
iptables -t nat -L OUTPUT -n -v | head -5
