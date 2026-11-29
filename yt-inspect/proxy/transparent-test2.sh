#!/system/bin/sh
# Redirect ALL outbound 443 into the proxy for a short window, then revert.
iptables -t nat -A OUTPUT -p tcp --dport 443 -j REDIRECT --to-ports 8080
echo "=== rule installed"
iptables -t nat -L OUTPUT -n -v | grep REDIRECT | head -2

am force-stop com.google.android.youtube.tv
sleep 1
am start -a android.intent.action.VIEW \
  -d 'https://www.youtube.com/watch?v=dQw4w9WgXcQ' \
  -n com.google.android.youtube.tv/com.google.android.apps.youtube.tv.activity.ShellActivity >/dev/null 2>&1

sleep 26

echo "=== playback state:"
dumpsys media_session 2>/dev/null | grep -m1 'state=PlaybackState'
dumpsys media_session 2>/dev/null | grep -m1 'metadata: size='

echo "=== redirect counters:"
iptables -t nat -L OUTPUT -n -v | grep REDIRECT | head -2

iptables -t nat -D OUTPUT -p tcp --dport 443 -j REDIRECT --to-ports 8080
echo "=== rule removed: $?"
