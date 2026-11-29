#!/system/bin/sh
# Install CA into the /system store (the path BoringSSL's default verify uses).
CA=/data/local/tmp/ca.pem

echo "=== mounts:"
mount | grep -E ' / | /system ' | head -4

mount -o remount,rw / 2>&1
echo "remount / rc=$?"

cp $CA /system/etc/security/cacerts/084b60e2.0 2>&1
cp $CA /system/etc/security/cacerts/ea752baa.0 2>&1
chown root:root /system/etc/security/cacerts/084b60e2.0 /system/etc/security/cacerts/ea752baa.0 2>&1
chmod 644 /system/etc/security/cacerts/084b60e2.0 /system/etc/security/cacerts/ea752baa.0 2>&1
chcon u:object_r:system_file:s0 /system/etc/security/cacerts/084b60e2.0 /system/etc/security/cacerts/ea752baa.0 2>&1

echo "=== system store count: $(ls /system/etc/security/cacerts | wc -l)"
echo "=== apex store count:   $(ls /apex/com.android.conscrypt/cacerts | wc -l)"
ls -lZ /system/etc/security/cacerts/084b60e2.0 2>&1
