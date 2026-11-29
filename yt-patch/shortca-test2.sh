#!/system/bin/sh
mount -o remount,rw / 2>/dev/null
cp /data/local/tmp/ca3.pem /system/etc/security/cacerts/084b60e2.0
cp /data/local/tmp/ca3.pem /system/etc/security/cacerts/ea752baa.0
chown root:root /system/etc/security/cacerts/084b60e2.0 /system/etc/security/cacerts/ea752baa.0
chmod 644 /system/etc/security/cacerts/084b60e2.0 /system/etc/security/cacerts/ea752baa.0
chcon u:object_r:system_file:s0 /system/etc/security/cacerts/084b60e2.0 /system/etc/security/cacerts/ea752baa.0
echo "sys=$(ls /system/etc/security/cacerts 2>/dev/null | wc -l)"

iptables -t nat -F OUTPUT 2>/dev/null
iptables -t nat -A OUTPUT -p tcp --dport 443 -j REDIRECT --to-ports 8080

am force-stop com.google.android.youtube.tv
sleep 2
am start -n com.google.android.youtube.tv/com.google.android.apps.youtube.tv.activity.ShellActivity >/dev/null 2>&1
sleep 18
echo "=== resumed:"
dumpsys activity activities 2>/dev/null | grep -E 'topResumedActivity' | head -1
