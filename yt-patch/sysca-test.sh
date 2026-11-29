#!/system/bin/sh
iptables -t nat -A OUTPUT -p tcp --dport 443 -j REDIRECT --to-ports 8080
echo "=== redirect installed"

logcat -c
am force-stop com.google.android.youtube.tv
sleep 1
am start -a android.intent.action.VIEW \
  -d 'https://www.youtube.com/watch?v=dQw4w9WgXcQ' \
  -n com.google.android.youtube.tv/com.google.android.apps.youtube.tv.activity.ShellActivity >/dev/null 2>&1

sleep 30

echo "=== yt playback:"
dumpsys media_session 2>/dev/null | grep -A6 'starboard com.google' | grep -E 'state=|metadata:' | head -3

echo "=== counters:"
iptables -t nat -L OUTPUT -n -v | grep REDIRECT | head -1

echo "=== cert errors:"
logcat -d -v brief 2>/dev/null | grep -iE 'cert|handshake' | grep -viE 'WindowManager|auditd|avc:' | tail -8

iptables -t nat -D OUTPUT -p tcp --dport 443 -j REDIRECT --to-ports 8080
echo "=== redirect removed"
