#!/system/bin/sh
# Install the lab CA into the Conscrypt APEX trust store (Android 14+).
set -x
mount -o remount,rw /apex/com.android.conscrypt 2>&1
echo "--- remount result: $?"

cp /data/local/tmp/ca.pem /apex/com.android.conscrypt/cacerts/ea752baa.0
cp /data/local/tmp/ca.pem /apex/com.android.conscrypt/cacerts/084b60e2.0
chown root:root /apex/com.android.conscrypt/cacerts/ea752baa.0 /apex/com.android.conscrypt/cacerts/084b60e2.0
chmod 644 /apex/com.android.conscrypt/cacerts/ea752baa.0 /apex/com.android.conscrypt/cacerts/084b60e2.0
chcon u:object_r:system_file:s0 /apex/com.android.conscrypt/cacerts/ea752baa.0 /apex/com.android.conscrypt/cacerts/084b60e2.0 2>&1

echo "=== installed:"
ls -lZ /apex/com.android.conscrypt/cacerts/ea752baa.0 /apex/com.android.conscrypt/cacerts/084b60e2.0 2>&1
echo "=== count now: $(ls /apex/com.android.conscrypt/cacerts | wc -l)"
mount -o remount,ro /apex/com.android.conscrypt 2>&1
echo "--- remount ro: $?"
