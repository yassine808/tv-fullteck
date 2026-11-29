#!/system/bin/sh
# Negative control: does the app use assets/ssl/certs from base.apk as its trust store?
APK=/data/local/tmp/base-nocerts.apk
P=$(pm path com.google.android.youtube.tv | head -1 | cut -d: -f2)
echo "target=$P"

# clean network state
iptables -t nat -F OUTPUT 2>/dev/null
settings put global http_proxy :0 2>/dev/null
settings delete global http_proxy 2>/dev/null

# unmount anything stale, then mount
umount "$P" 2>/dev/null
umount "$P" 2>/dev/null
chown system:system $APK
chmod 644 $APK
chcon u:object_r:apk_data_file:s0 $APK
mount --bind $APK "$P"
echo "mount rc=$?  mounts=$(mount | grep -c base-nocerts)"
echo "size now: $(stat -c %s "$P")  local: $(stat -c %s $APK)"

am force-stop com.google.android.youtube.tv
sleep 2
rm -rf /data/data/com.google.android.youtube.tv/cache/* 2>/dev/null
rm -f /data/data/com.google.android.youtube.tv/files/.starboard.* 2>/dev/null
echo "cache cleared, starboard files left: $(ls /data/data/com.google.android.youtube.tv/files/ | wc -l)"

am start -n com.google.android.youtube.tv/com.google.android.apps.youtube.tv.activity.ShellActivity >/dev/null 2>&1
sleep 22
echo "=== top:"
dumpsys activity activities 2>/dev/null | grep -E 'topResumedActivity' | head -1
screencap -p /data/local/tmp/nocerts.png
echo "screenshot done"
