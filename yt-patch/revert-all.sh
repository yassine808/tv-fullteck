#!/system/bin/sh
# Full revert: unmount the patched APK, remove both CA installs, clear proxy.

P=$(pm path com.google.android.youtube.tv | head -1 | cut -d: -f2)
umount "$P" 2>&1
echo "=== base.apk after umount:"
ls -l "$P"

mount -o remount,rw /apex/com.android.conscrypt 2>/dev/null
rm -f /apex/com.android.conscrypt/cacerts/084b60e2.0 /apex/com.android.conscrypt/cacerts/ea752baa.0
mount -o remount,ro /apex/com.android.conscrypt 2>/dev/null
rm -f /system/etc/security/cacerts/084b60e2.0 /system/etc/security/cacerts/ea752baa.0

iptables -t nat -D OUTPUT -p tcp --dport 443 -j REDIRECT --to-ports 8080 2>/dev/null
settings put global http_proxy :0
settings delete global http_proxy >/dev/null 2>&1

echo "=== apex certs: $(ls /apex/com.android.conscrypt/cacerts | wc -l)"
echo "=== system certs: $(ls /system/etc/security/cacerts | wc -l)"
echo "=== redirect rules: $(iptables -t nat -L OUTPUT -n | grep -c REDIRECT)"
