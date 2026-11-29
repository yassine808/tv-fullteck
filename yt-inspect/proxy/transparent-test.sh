#!/system/bin/sh
# Redirect the app's direct 443 traffic into the local proxy, test, then revert.
UID_YT=10054

iptables -t nat -A OUTPUT -m owner --uid-owner $UID_YT -p tcp --dport 443 -j REDIRECT --to-ports 8080
echo "=== rule installed:"
iptables -t nat -L OUTPUT -n -v | grep -E '8080|REDIRECT' | head -3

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
iptables -t nat -L OUTPUT -n -v | grep -E '8080' | head -3

iptables -t nat -D OUTPUT -m owner --uid-owner $UID_YT -p tcp --dport 443 -j REDIRECT --to-ports 8080
echo "=== rule removed: $?"
