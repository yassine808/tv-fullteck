#!/system/bin/sh
# Install the lab CA into the Conscrypt APEX trust store (Android 14+).
# Usage: adb push ca.pem /data/local/tmp/ca.pem
#        adb shell sh /data/local/tmp/install-ca.sh
# Writes to /apex/com.android.conscrypt and remounts it read-only again on exit.
set -x
APEX=/apex/com.android.conscrypt
CA=/data/local/tmp/ca.pem
H1=$APEX/cacerts/ea752baa.0
H2=$APEX/cacerts/084b60e2.0

[ -s "$CA" ] || { echo "missing $CA" >&2; exit 1; }

# Put the APEX back read-only on every exit, including a failed copy below.
trap 'mount -o remount,ro $APEX 2>/dev/null' 0

mount -o remount,rw $APEX || { echo "remount rw failed" >&2; exit 1; }
cp "$CA" "$H1" || exit 1
cp "$CA" "$H2" || exit 1
chown root:root "$H1" "$H2" || exit 1
chmod 644 "$H1" "$H2" || exit 1
chcon u:object_r:system_file:s0 "$H1" "$H2" || exit 1
cmp -s "$CA" "$H1" && cmp -s "$CA" "$H2" || { echo "content mismatch after copy" >&2; exit 1; }

echo "=== installed:"
ls -lZ "$H1" "$H2"
echo "=== count now: $(ls $APEX/cacerts | wc -l)"
