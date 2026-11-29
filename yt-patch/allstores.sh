#!/system/bin/sh
echo "=== all cacerts dirs:"
find / -maxdepth 5 -type d -name cacerts 2>/dev/null
echo "=== their counts:"
for d in $(find / -maxdepth 5 -type d -name cacerts 2>/dev/null); do echo "$d -> $(ls $d 2>/dev/null | wc -l)"; done
echo "=== inode compare:"
stat -c '%d:%i %n' /system/etc/security/cacerts /apex/com.android.conscrypt/cacerts 2>/dev/null
echo "=== mounts mentioning cacert:"
mount 2>/dev/null | grep -i cacert
echo "=== other cert dirs:"
find / -maxdepth 5 -type d \( -name 'certificates' -o -name 'certs' -o -name 'security' \) 2>/dev/null | grep -vE '^/proc|^/sys' | head -20
