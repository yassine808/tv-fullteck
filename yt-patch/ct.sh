#!/system/bin/sh
echo "=== conntrack entries for 443 (first 12):"
cat /proc/net/nf_conntrack 2>/dev/null | grep 'dport=443' | head -12
echo "=== count:"
cat /proc/net/nf_conntrack 2>/dev/null | grep -c 'dport=443'
echo "=== sample raw line:"
cat /proc/net/nf_conntrack 2>/dev/null | head -3
