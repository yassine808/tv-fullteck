#!/system/bin/sh
# Finish the revert: stop the app, unmount the patched APK, clear the system CA.

am force-stop com.google.android.youtube.tv
sleep 2

P=$(pm path com.google.android.youtube.tv | head -1 | cut -d: -f2)
umount "$P" 2>&1
echo "=== after umount:"
ls -l "$P"

mount -o remount,rw / 2>&1
rm -f /system/etc/security/cacerts/084b60e2.0 /system/etc/security/cacerts/ea752baa.0
echo "=== system certs: $(ls /system/etc/security/cacerts | wc -l)"
echo "=== apex certs: $(ls /apex/com.android.conscrypt/cacerts | wc -l)"
echo "=== proxy: [$(settings get global http_proxy)]"
