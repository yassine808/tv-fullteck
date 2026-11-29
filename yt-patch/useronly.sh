#!/system/bin/sh
# Remove CA from system + apex stores, keep ONLY the user store.
rm -f /system/etc/security/cacerts/084b60e2.0 /system/etc/security/cacerts/ea752baa.0
rm -f /apex/com.android.conscrypt/cacerts/084b60e2.0 /apex/com.android.conscrypt/cacerts/ea752baa.0
echo "sys=$(ls /system/etc/security/cacerts 2>/dev/null | wc -l) apex=$(ls /apex/com.android.conscrypt/cacerts 2>/dev/null | wc -l)"
echo "user=$(ls /data/misc/keychain/cacerts-added 2>/dev/null | tr '\n' ' ')"

iptables -t nat -F OUTPUT 2>/dev/null
iptables -t nat -A OUTPUT -p tcp --dport 443 -j REDIRECT --to-ports 8080
echo "redirects=$(iptables -t nat -L OUTPUT -n 2>/dev/null | grep -c REDIRECT)"

am force-stop com.google.android.youtube.tv
sleep 2
am start -n com.google.android.youtube.tv/com.google.android.apps.youtube.tv.activity.ShellActivity >/dev/null 2>&1
sleep 18
echo "=== resumed:"
dumpsys activity activities 2>/dev/null | grep -E 'topResumedActivity' | head -1
