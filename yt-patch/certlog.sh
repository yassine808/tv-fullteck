#!/system/bin/sh
# Capture Cobalt's own logging during a failed MITM handshake.
iptables -t nat -A OUTPUT -p tcp --dport 443 -j REDIRECT --to-ports 8080
logcat -c
am force-stop com.google.android.youtube.tv
sleep 1
am start -a android.intent.action.VIEW \
  -d 'https://www.youtube.com/watch?v=dQw4w9WgXcQ' \
  -n com.google.android.youtube.tv/com.google.android.apps.youtube.tv.activity.ShellActivity >/dev/null 2>&1
sleep 18
logcat -d -v brief > /data/local/tmp/yt-cert.log 2>&1
iptables -t nat -D OUTPUT -p tcp --dport 443 -j REDIRECT --to-ports 8080
echo "=== lines: $(wc -l < /data/local/tmp/yt-cert.log)"
echo "=== cert/ssl/verify hits:"
grep -iE 'ssl|cert|trust|verify|handshake|x509|pinning' /data/local/tmp/yt-cert.log | grep -viE 'WindowManager|auditd|avc:' | head -40
