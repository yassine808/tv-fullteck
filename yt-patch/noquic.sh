#!/system/bin/sh
# Block QUIC so Cobalt falls back to TCP, where the proxy can see the URLs.
iptables -I OUTPUT -p udp --dport 443 -j REJECT 2>/dev/null
ip6tables -I OUTPUT -p udp --dport 443 -j REJECT 2>/dev/null
echo "=== udp rules:"
iptables -L OUTPUT -n -v | head -6
echo "=== ip6 rules:"
ip6tables -L OUTPUT -n -v | head -6
