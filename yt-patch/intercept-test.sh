#!/system/bin/sh
# Full interception test: system CA for Cronet + redirect for Cobalt.
set -x
mount -o remount,rw /apex/com.android.conscrypt
cp /data/local/tmp/ca.pem /apex/com.android.conscrypt/cacerts/084b60e2.0
cp /data/local/tmp/ca.pem /apex/com.android.conscrypt/cacerts/ea752baa.0
chown root:root /apex/com.android.conscrypt/cacerts/084b60e2.0 /apex/com.android.conscrypt/cacerts/ea752baa.0
chmod 644 /apex/com.android.conscrypt/cacerts/084b60e2.0 /apex/com.android.conscrypt/cacerts/ea752baa.0
chcon u:object_r:system_file:s0 /apex/com.android.conscrypt/cacerts/084b60e2.0 /apex/com.android.conscrypt/cacerts/ea752baa.0
mount -o remount,ro /apex/com.android.conscrypt

iptables -t nat -A OUTPUT -p tcp --dport 443 -j REDIRECT --to-ports 8080
echo "=== redirect:"
iptables -t nat -L OUTPUT -n -v | grep REDIRECT | head -2

am force-stop com.google.android.youtube.tv
sleep 1
am start -a android.intent.action.VIEW \
  -d 'https://www.youtube.com/watch?v=dQw4w9WgXcQ' \
  -n com.google.android.youtube.tv/com.google.android.apps.youtube.tv.activity.ShellActivity >/dev/null 2>&1
sleep 26

echo "=== state:"
dumpsys media_session 2>/dev/null | grep -m2 -E 'state=|metadata: size='
echo "=== redirect counters:"
iptables -t nat -L OUTPUT -n -v | grep REDIRECT | head -2

iptables -t nat -D OUTPUT -p tcp --dport 443 -j REDIRECT --to-ports 8080
echo "=== redirect removed"
