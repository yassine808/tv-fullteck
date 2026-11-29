#!/system/bin/sh
am force-stop com.google.android.youtube.tv
sleep 2
P=$(pm path com.google.android.youtube.tv | head -1 | cut -d: -f2)
umount "$P" 2>&1
echo "=== after umount:"
ls -l "$P"
settings put global http_proxy :0
settings delete global http_proxy >/dev/null 2>&1
echo "=== proxy: [$(settings get global http_proxy)]"
echo "=== redirects: $(iptables -t nat -L OUTPUT -n | grep -c REDIRECT)"
echo "=== js cache:"
ls -l /data/data/com.google.android.youtube.tv/cache/cache/uncompiled_js 2>/dev/null | head -8
echo "count: $(ls /data/data/com.google.android.youtube.tv/cache/cache/uncompiled_js 2>/dev/null | wc -l)"
echo "total: $(du -sh /data/data/com.google.android.youtube.tv/cache/cache/uncompiled_js 2>/dev/null | cut -f1)"
echo "=== compiled_js:"
ls -l /data/data/com.google.android.youtube.tv/cache/cache/compiled_js 2>/dev/null | head -5
echo "count: $(ls /data/data/com.google.android.youtube.tv/cache/cache/compiled_js 2>/dev/null | wc -l)"
