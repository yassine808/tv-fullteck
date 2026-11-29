#!/system/bin/sh
echo "=== uid 10056 tcp:"
cat /proc/net/tcp /proc/net/tcp6 2>/dev/null | awk '$8 == 10056 {print "  "$2" -> "$3" st="$4}'
echo "=== ALL udp (any uid), local -> remote:"
cat /proc/net/udp /proc/net/udp6 2>/dev/null | awk 'NR>1 {print "  "$2" -> "$3" uid="$8" st="$4}'
echo "=== ip6tables counters:"
ip6tables -L OUTPUT -n -v 2>/dev/null | head -6
echo "=== iptables filter OUTPUT:"
iptables -L OUTPUT -n -v 2>/dev/null | head -8
