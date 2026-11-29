#!/system/bin/sh
# Full restore to stock.
iptables -t nat -F OUTPUT 2>/dev/null
settings put global http_proxy :0 2>/dev/null
settings delete global http_proxy 2>/dev/null

mount -o remount,rw / 2>/dev/null
mount -o remount,rw /apex/com.android.conscrypt 2>/dev/null

rm -f /system/etc/security/cacerts/084b60e2.0
rm -f /system/etc/security/cacerts/ea752baa.0
rm -f /apex/com.android.conscrypt/cacerts/084b60e2.0
rm -f /apex/com.android.conscrypt/cacerts/ea752baa.0
rm -f /data/misc/keychain/cacerts-added/084b60e2.0

mount -o remount,ro /apex/com.android.conscrypt 2>/dev/null

echo "sys=$(ls /system/etc/security/cacerts | wc -l)  apex=$(ls /apex/com.android.conscrypt/cacerts | wc -l)"
echo "user=$(ls /data/misc/keychain/cacerts-added 2>/dev/null | wc -l)"
echo "proxy=$(settings get global http_proxy)"
echo "redirects=$(iptables -t nat -L OUTPUT -n 2>/dev/null | grep -c REDIRECT)"
echo "base.apk=$(stat -c %s /data/app/*/com.google.android.youtube.tv*/base.apk 2>/dev/null | head -1)"
echo "mounts over apk: $(mount 2>/dev/null | grep -c 'base.apk')"
echo "java: $(pgrep -f Mitm | wc -l)"
