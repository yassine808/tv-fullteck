#!/system/bin/sh
echo "=== /system/etc/security:"
ls -la /system/etc/security/ 2>&1
echo "=== is cacerts a symlink?"
ls -ld /system/etc/security/cacerts 2>&1
echo "=== bundle files anywhere:"
find /system /product /vendor /apex -maxdepth 4 -type f \( -name '*.crt' -o -name '*.pem' -o -name 'ca-certificates*' -o -name '*.p12' \) 2>/dev/null | head -20
echo "=== user store:"
ls -la /data/misc/keychain/ 2>&1 | head -12
echo "=== cacerts-added:"
ls /data/misc/keychain/cacerts-added 2>/dev/null | head -5
echo "count=$(ls /data/misc/keychain/cacerts-added 2>/dev/null | wc -l)"
