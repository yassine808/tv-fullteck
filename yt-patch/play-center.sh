#!/system/bin/sh
iptables -t nat -A OUTPUT -p tcp --dport 443 -j REDIRECT --to-ports 8080 2>/dev/null
am force-stop com.google.android.youtube.tv
sleep 1
am start -n com.google.android.youtube.tv/com.google.android.apps.youtube.tv.activity.ShellActivity >/dev/null 2>&1
sleep 10
echo "=== pressing center"
input keyevent 23
sleep 12
echo "=== state:"
dumpsys media_session 2>/dev/null | grep -A2 'com.google.android.youtube.tv' | grep -E 'state=PlaybackState|metadata' | head -4
echo "=== surfaces:"
dumpsys SurfaceFlinger --list 2>/dev/null | grep -icE 'surfaceview'
echo "=== googlevideo conns:"
ss -tn 2>/dev/null | grep -c ':443' || netstat -tn 2>/dev/null | grep -c ':443'
