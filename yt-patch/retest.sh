#!/system/bin/sh
iptables -t nat -A OUTPUT -p tcp --dport 443 -j REDIRECT --to-ports 8080 2>/dev/null
am force-stop com.google.android.youtube.tv
sleep 2
am start -n com.google.android.youtube.tv/com.google.android.apps.youtube.tv.activity.ShellActivity >/dev/null 2>&1
sleep 20
echo "=== media session:"
dumpsys media_session 2>/dev/null | grep -A2 'package=com.google.android.youtube.tv' | grep -E 'state=|metadata' | head -4
