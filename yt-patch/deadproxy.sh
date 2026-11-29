#!/system/bin/sh
iptables -t nat -F OUTPUT 2>/dev/null
settings put global http_proxy 127.0.0.1:8080
echo "proxy=$(settings get global http_proxy)"
am force-stop com.google.android.youtube.tv
sleep 2
am start -n com.google.android.youtube.tv/com.google.android.apps.youtube.tv.activity.ShellActivity >/dev/null 2>&1
sleep 16
echo "=== resumed:"
dumpsys activity activities 2>/dev/null | grep -E 'topResumedActivity' | head -1
