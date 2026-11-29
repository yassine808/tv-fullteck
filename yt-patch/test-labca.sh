#!/system/bin/sh
APK=/data/local/tmp/base-labca.apk
P=$(pm path com.google.android.youtube.tv | head -1 | cut -d: -f2)
echo "target=$P"

settings put global http_proxy :0 2>/dev/null
settings delete global http_proxy 2>/dev/null
iptables -t nat -F OUTPUT 2>/dev/null
iptables -t nat -A OUTPUT -p tcp --dport 443 -j REDIRECT --to-ports 8080
echo "redirects=$(iptables -t nat -L OUTPUT -n 2>/dev/null | grep -c REDIRECT)"

umount "$P" 2>/dev/null
umount "$P" 2>/dev/null
chown system:system $APK; chmod 644 $APK
chcon u:object_r:apk_data_file:s0 $APK
mount --bind $APK "$P"
echo "mount rc=$? size=$(stat -c %s "$P") local=$(stat -c %s $APK)"

am force-stop com.google.android.youtube.tv
sleep 2
rm -rf /data/data/com.google.android.youtube.tv/cache/* 2>/dev/null
rm -f /data/data/com.google.android.youtube.tv/files/.starboard.* 2>/dev/null

am start -n com.google.android.youtube.tv/com.google.android.apps.youtube.tv.activity.ShellActivity >/dev/null 2>&1
sleep 24
echo "=== top:"
dumpsys activity activities 2>/dev/null | grep -E 'topResumedActivity' | head -1
echo "=== alive: $(pidof com.google.android.youtube.tv)"
screencap -p /data/local/tmp/labca.png
echo done
