#!/system/bin/sh
echo "=== conntrack dports for 192.168.1.45 ==="
cat /proc/net/nf_conntrack 2>/dev/null | grep 'src=192.168.1.45 ' | grep -o 'dport=[0-9]*' | sort -t= -k2 -n | uniq -c
echo "=== conntrack lines not dport 443 ==="
cat /proc/net/nf_conntrack 2>/dev/null | grep 'src=192.168.1.45 ' | grep -v 'dport=443' | head -20
echo "=== netstats uid 10056 ==="
dumpsys netstats detail 2>/dev/null | grep -A8 'uid=10056' | head -40
echo "=== netstats iface totals ==="
dumpsys netstats detail 2>/dev/null | grep -E 'iface=|rxBytes=|txBytes=' | head -20
