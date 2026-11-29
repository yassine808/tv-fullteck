#!/system/bin/sh
# Overlay the CA-patched base.apk on the installed one via bind mount.
# PackageManager keeps the original Google signature cached, so GMS stays happy,
# while the app's asset reader sees our added CA.
P=$(pm path com.google.android.youtube.tv | head -1 | cut -d: -f2)
echo "base=$P"
ls -l "$P"

mount --bind /data/local/tmp/patched-base.apk "$P"
echo "mount rc=$?"

ls -l "$P"
echo "=== mount table:"
mount | grep -c patched-base
