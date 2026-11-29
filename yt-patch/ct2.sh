#!/system/bin/sh
echo "=== ipv6 addrs ==="
ip -6 addr show 2>/dev/null | head -20
echo "=== ipv6 route ==="
ip -6 route 2>/dev/null | head -10
echo "=== ip6tables nat ==="
ip6tables -t nat -L OUTPUT -n -v 2>&1 | head -8
echo "=== conntrack 443 with bytes ==="
cat /proc/net/nf_conntrack 2>/dev/null | grep 'dport=443' | sed 's/.*src=\([0-9.]*\) dst=\([0-9.]*\).*sport=\([0-9]*\) dport=443.*bytes=\([0-9]*\).*/\1 sport=\3 bytes=\4/' | sort -t= -k4 -n | tail -15
echo "=== raw conntrack sample ==="
cat /proc/net/nf_conntrack 2>/dev/null | grep 'dport=443' | head -2
