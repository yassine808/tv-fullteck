#!/system/bin/sh
echo "=== counters A ==="
iptables -t nat -L OUTPUT -n -v | awk 'NR==2 || /REDIRECT/'
cat /proc/net/dev | awk 'NR>2 {print $1, $2, $10}'
echo "=== established to :443 for uid 10056 ==="
cat /proc/net/tcp /proc/net/tcp6 2>/dev/null | awk '$8==10056 && $4=="01" {print $2, $3}'
sleep 12
echo "=== counters B ==="
iptables -t nat -L OUTPUT -n -v | awk 'NR==2 || /REDIRECT/'
cat /proc/net/dev | awk 'NR>2 {print $1, $2, $10}'
