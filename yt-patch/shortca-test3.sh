#!/system/bin/sh
mount -o remount,rw / 2>/dev/null
mount -o remount,rw /apex/com.android.conscrypt 2>/dev/null
echo "apex rw test: $(touch /apex/com.android.conscrypt/cacerts/.rwtest 2>&1 && echo yes || echo no)"
rm -f /apex/com.android.conscrypt/cacerts/.rwtest

for d in /system/etc/security/cacerts /apex/com.android.conscrypt/cacerts; do
  cp /data/local/tmp/ca3.pem $d/084b60e2.0 2>/dev/null
  cp /data/local/tmp/ca3.pem $d/ea752baa.0 2>/dev/null
  chown root:root $d/084b60e2.0 $d/ea752baa.0 2>/dev/null
  chmod 644 $d/084b60e2.0 $d/ea752baa.0 2>/dev/null
  chcon u:object_r:system_file:s0 $d/084b60e2.0 $d/ea752baa.0 2>/dev/null
  echo "$d -> $(ls $d | wc -l) files"
done
echo "--- verify installed CA is the 397d one:"
openssl x509 -in /system/etc/security/cacerts/084b60e2.0 -noout -enddate 2>/dev/null || echo "(no openssl on device)"
md5sum /system/etc/security/cacerts/084b60e2.0 /apex/com.android.conscrypt/cacerts/084b60e2.0 /data/local/tmp/ca3.pem 2>/dev/null

iptables -t nat -F OUTPUT 2>/dev/null
iptables -t nat -A OUTPUT -p tcp --dport 443 -j REDIRECT --to-ports 8080

am force-stop com.google.android.youtube.tv
sleep 2
am start -n com.google.android.youtube.tv/com.google.android.apps.youtube.tv.activity.ShellActivity >/dev/null 2>&1
sleep 18
echo "=== resumed:"
dumpsys activity activities 2>/dev/null | grep -E 'topResumedActivity' | head -1
