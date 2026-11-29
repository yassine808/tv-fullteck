#!/system/bin/sh
mkdir -p /data/misc/keychain/cacerts-added
cp /data/local/tmp/ca.pem /data/misc/keychain/cacerts-added/084b60e2.0
chown system:system /data/misc/keychain/cacerts-added/084b60e2.0
chmod 644 /data/misc/keychain/cacerts-added/084b60e2.0
chcon u:object_r:system_data_file:s0 /data/misc/keychain/cacerts-added/084b60e2.0 2>/dev/null
restorecon /data/misc/keychain/cacerts-added/084b60e2.0 2>/dev/null
echo "user store: $(ls /data/misc/keychain/cacerts-added | tr '\n' ' ')"

iptables -t nat -F OUTPUT 2>/dev/null
iptables -t nat -A OUTPUT -p tcp --dport 443 -j REDIRECT --to-ports 8080
echo "redirects=$(iptables -t nat -L OUTPUT -n 2>/dev/null | grep -c REDIRECT)"

am force-stop com.google.android.youtube.tv
sleep 2
am start -n com.google.android.youtube.tv/com.google.android.apps.youtube.tv.activity.ShellActivity >/dev/null 2>&1
sleep 20
echo "=== resumed:"
dumpsys activity activities 2>/dev/null | grep -E 'topResumedActivity' | head -1
