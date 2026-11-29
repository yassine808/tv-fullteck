#!/system/bin/sh
iptables -t nat -D OUTPUT -p tcp --dport 443 -j REDIRECT --to-ports 8080 2>/dev/null
iptables -t nat -D OUTPUT -p tcp --dport 443 -j REDIRECT --to-ports 8080 2>/dev/null
echo "=== nat OUTPUT now:"
iptables -t nat -L OUTPUT -n -v 2>/dev/null | grep -c REDIRECT
am force-stop com.google.android.youtube.tv
sleep 2
am start -n com.google.android.youtube.tv/com.google.android.apps.youtube.tv.activity.ShellActivity >/dev/null 2>&1
sleep 18
echo "=== media session:"
dumpsys media_session 2>/dev/null | grep -A2 'package=com.google.android.youtube.tv' | grep -E 'state=|metadata' | head -4
