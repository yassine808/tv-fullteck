#!/system/bin/sh
# Mount the all-CA base.apk, then run a full interception test.
P=$(pm path com.google.android.youtube.tv | head -1 | cut -d: -f2)
echo "base=$P"

am force-stop com.google.android.youtube.tv
sleep 1

umount "$P" 2>/dev/null
mount --bind /data/local/tmp/allca-base.apk "$P"
echo "mount rc=$?"
ls -l "$P"

iptables -t nat -A OUTPUT -p tcp --dport 443 -j REDIRECT --to-ports 8080
echo "=== redirect installed"

am start -a android.intent.action.VIEW \
  -d 'https://www.youtube.com/watch?v=dQw4w9WgXcQ' \
  -n com.google.android.youtube.tv/com.google.android.apps.youtube.tv.activity.ShellActivity >/dev/null 2>&1

sleep 26

echo "=== state:"
dumpsys media_session 2>/dev/null | grep -m2 -E 'state=|metadata: size='

echo "=== redirect counters:"
iptables -t nat -L OUTPUT -n -v | grep REDIRECT | head -2

iptables -t nat -D OUTPUT -p tcp --dport 443 -j REDIRECT --to-ports 8080
echo "=== redirect removed"
