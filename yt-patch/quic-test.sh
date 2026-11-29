#!/system/bin/sh
# Force TCP (block QUIC), install CA in both stores, intercept, observe.
CA=/data/local/tmp/ca.pem

mount -o remount,rw /apex/com.android.conscrypt 2>/dev/null
cp $CA /apex/com.android.conscrypt/cacerts/084b60e2.0
cp $CA /apex/com.android.conscrypt/cacerts/ea752baa.0
chown root:root /apex/com.android.conscrypt/cacerts/084b60e2.0 /apex/com.android.conscrypt/cacerts/ea752baa.0
chmod 644 /apex/com.android.conscrypt/cacerts/084b60e2.0 /apex/com.android.conscrypt/cacerts/ea752baa.0
chcon u:object_r:system_file:s0 /apex/com.android.conscrypt/cacerts/084b60e2.0 /apex/com.android.conscrypt/cacerts/ea752baa.0
mount -o remount,ro /apex/com.android.conscrypt 2>/dev/null
echo "apex certs: $(ls /apex/com.android.conscrypt/cacerts | wc -l)"

iptables -A OUTPUT -p udp --dport 443 -j DROP
iptables -t nat -A OUTPUT -p tcp --dport 443 -j REDIRECT --to-ports 8080
echo "=== rules:"
iptables -L OUTPUT -n -v | grep -E 'DROP|443' | head -3
iptables -t nat -L OUTPUT -n -v | grep REDIRECT | head -2

logcat -c
am force-stop com.google.android.youtube.tv
sleep 1
am start -a android.intent.action.VIEW \
  -d 'https://www.youtube.com/watch?v=dQw4w9WgXcQ' \
  -n com.google.android.youtube.tv/com.google.android.apps.youtube.tv.activity.ShellActivity >/dev/null 2>&1

sleep 32

echo "=== yt playback:"
dumpsys media_session 2>/dev/null | grep -A6 'starboard com.google' | grep -E 'state=|metadata:' | head -3

echo "=== counters:"
iptables -L OUTPUT -n -v | grep DROP | head -1
iptables -t nat -L OUTPUT -n -v | grep REDIRECT | head -1

echo "=== cert errors:"
logcat -d -v brief 2>/dev/null | grep -iE 'cert|handshake|ssl' | grep -viE 'WindowManager|auditd|avc:|ConnectivityService' | tail -12

iptables -D OUTPUT -p udp --dport 443 -j DROP
iptables -t nat -D OUTPUT -p tcp --dport 443 -j REDIRECT --to-ports 8080
echo "=== reverted"
